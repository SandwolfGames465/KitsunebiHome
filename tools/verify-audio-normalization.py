#!/usr/bin/env python3
"""Fail closed unless BOTH shipped libvlc binaries match registration-tested builds.

Default uses audited SHA256 identities, ELF machine and AAR equality (stdlib only).
--deep additionally executes each ELF's static compressor registration with Unicorn.
It does not decode audio, execute DSP or prove a hard output ceiling.
"""
import argparse
import hashlib
import io
from pathlib import Path
import struct
import sys
import zipfile

VERIFIED = {
    "armeabi-v7a": (40, "041d2c273667ad6fa1149c58fe5f4c4a9feac9383d92de62c0e37d95a1eb0140"),
    "arm64-v8a": (183, "65d21db2fda2d579d4aeeab6f7641098c72e71eb0a57e7eee7767ab0405bfb6c"),
}
FLAGS = {
    "compressor-rms-peak", "compressor-attack", "compressor-release",
    "compressor-threshold", "compressor-ratio", "compressor-knee",
    "compressor-makeup-gain",
}

def registered_module(data, target, required):
    # Optional audit dependencies, never downloaded or installed by the build.
    from elftools.elf.elffile import ELFFile
    from unicorn import Uc, UC_ARCH_ARM64, UC_ARCH_ARM, UC_MODE_ARM, UC_HOOK_CODE
    from unicorn.arm_const import UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3, UC_ARM_REG_SP, UC_ARM_REG_LR, UC_ARM_REG_PC
    from unicorn.arm64_const import UC_ARM64_REG_X0, UC_ARM64_REG_X1, UC_ARM64_REG_X2, UC_ARM64_REG_X3, UC_ARM64_REG_X4, UC_ARM64_REG_SP, UC_ARM64_REG_LR, UC_ARM64_REG_PC
    elf = ELFFile(io.BytesIO(data))
    wide = elf.elfclass == 64
    width = 8 if wide else 4
    machine = "EM_AARCH64" if wide else "EM_ARM"
    if elf["e_machine"] != machine:
        raise ValueError("unexpected ELF architecture")
    uc = Uc(UC_ARCH_ARM64 if wide else UC_ARCH_ARM, UC_MODE_ARM)
    segments = [s for s in elf.iter_segments() if s["p_type"] == "PT_LOAD"]
    top = max(s["p_vaddr"] + s["p_memsz"] for s in segments)
    uc.mem_map(0, (top + 4095) & ~4095)
    for segment in segments:
        uc.mem_write(segment["p_vaddr"], segment.data())
    # Load at zero. ARM REL relative addresses already contain their addend.
    # AArch64 RELA explicitly stores its relative addend outside mapped data.
    for section in elf.iter_sections():
        if section["sh_type"] == "SHT_RELA":
            for rel in section.iter_relocations():
                if rel["r_info_type"] == 1027:
                    uc.mem_write(rel["r_offset"], struct.pack("<Q", rel["r_addend"]))
    symbols = elf.get_section_by_name(".dynsym").get_symbol_by_name("vlc_static_modules")
    if not symbols:
        raise ValueError("no static module table")
    table = symbols[0]
    def pointer(address):
        return int.from_bytes(uc.mem_read(address, width), "little")
    callback, end, stack = 0x70000000, 0x70000100, 0x71000000
    uc.mem_map(callback, 4096)
    uc.mem_map(stack, 0x10000)
    regs = ([UC_ARM64_REG_X0, UC_ARM64_REG_X1, UC_ARM64_REG_X2, UC_ARM64_REG_X3, UC_ARM64_REG_X4] if wide
            else [UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3])
    sp, lr, pc = ((UC_ARM64_REG_SP, UC_ARM64_REG_LR, UC_ARM64_REG_PC) if wide
                  else (UC_ARM_REG_SP, UC_ARM_REG_LR, UC_ARM_REG_PC))
    state = {}
    def text(address):
        return bytes(uc.mem_read(address, 200)).split(b"\0")[0].decode("utf-8")
    def registration(vm, address, size, user):
        args = [vm.reg_read(r) for r in regs]
        prop, value = args[2], args[3]
        extra = lambda: args[4] if wide else pointer(vm.reg_read(sp))
        if prop == 0:  # VLC_MODULE_CREATE returns a dummy module handle.
            vm.mem_write(value, (0x1234).to_bytes(width, "little"))
        elif prop == 1:  # VLC_CONFIG_CREATE returns a dummy config handle.
            vm.mem_write(extra(), (0x5678).to_bytes(width, "little"))
        elif prop == 0x107:  # VLC_MODULE_NAME
            state["name"] = text(value)
            if state["name"] != target:
                vm.emu_stop()
                return
        elif prop == 0x101:  # VLC_MODULE_SHORTCUT count + string-pointer array
            array = extra()
            for index in range(value):
                state.setdefault("strings", set()).add(text(pointer(array + index * width)))
        elif prop in (0x102, 0x1000):  # capability and config names
            state.setdefault("strings", set()).add(text(value))
        elif prop in (0x104, 0x105):  # Open and Close callbacks
            state.setdefault("callbacks", []).append(extra())
        vm.reg_write(regs[0], 0)
        vm.reg_write(pc, vm.reg_read(lr))
    uc.hook_add(UC_HOOK_CODE, registration, begin=callback, end=callback)
    for index in range(table["st_size"] // width):
        entry = pointer(table["st_value"] + index * width)
        if not entry:
            break
        state.clear()
        uc.reg_write(sp, stack + 0x8000)
        uc.reg_write(lr, end)
        uc.reg_write(regs[0], callback)
        uc.reg_write(regs[1], 0)
        uc.emu_start(entry, end, count=10000)
        if state.get("name") == target:
            if not required.issubset(state.get("strings", set())):
                raise ValueError(target + " missing registered capability/config options")
            callbacks = state.get("callbacks", [])
            executable = [s for s in segments if s["p_flags"] & 1]
            if len(callbacks) != 2 or not all(any(s["p_vaddr"] <= (v & ~1) < s["p_vaddr"] + s["p_memsz"] for s in executable) for v in callbacks):
                raise ValueError(target + " Open/Close callbacks are not executable")
            return entry, sorted(state["strings"])
    raise ValueError(target + " not registered")

def verify(root, deep=False):
    with zipfile.ZipFile(root / "libs/vlc.aar") as archive:
        for abi, (machine, digest) in VERIFIED.items():
            path = root / "libs/jni" / abi / "libvlc.so"
            data = path.read_bytes()
            if data[:6] not in (b"\x7fELF\x01\x01", b"\x7fELF\x02\x01") or struct.unpack_from("<H", data, 18)[0] != machine:
                raise ValueError(str(path) + ": invalid ELF machine")
            if hashlib.sha256(data).hexdigest() != digest:
                raise ValueError(str(path) + ": unverified LibVLC; repeat module audit before updating digest")
            if archive.read("jni/" + abi + "/libvlc.so") != data:
                raise ValueError(abi + ": unpacked library does not match the shipped AAR")
            if deep:
                entry, flags = registered_module(data, "compressor", FLAGS | {"audio filter"})
                print(abi, "executed compressor registration", hex(entry), ", ".join(flags))
                entry, flags = registered_module(data, "android_audiotrack", {"audio output", "audiotrack", "audiotrack-session-id"})
                print(abi, "executed AudioTrack session option registration", hex(entry), ", ".join(flags))
                entry, flags = registered_module(data, "scaletempo", {"audio filter"})
                print(abi, "executed normal-pitch rate filter registration", hex(entry), ", ".join(flags))
                entry, flags = registered_module(data, "adaptive", {"demux", "adaptive-maxbuffer", "adaptive-livedelay", "adaptive-lowlatency"})
                print(abi, "executed adaptive read-ahead option registration", hex(entry), ", ".join(flags))
            else:
                print(abi, "matches registration-audited compressor binary and AAR")
    return True

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--deep", action="store_true")
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1])
    args = parser.parse_args()
    try:
        verify(args.root, args.deep)
    except Exception as exc:
        sys.exit("Audio normalization verification FAILED: " + str(exc))
