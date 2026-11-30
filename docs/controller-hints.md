Controller hints use only the input device reporting the qualifying event, never a scan of connected hardware. Exact device-reported vendor/product pairs require gamepad or joystick sources and a nonvirtual device. They select terminology only, not authenticated provenance. Unknown IDs and ambiguous names retain generic A/B/X/Y hints. Physical mappings, learned bindings and remote vector artwork are unchanged.

Xbox 360 vendor 045e products 028e, 028f, 0291, 02a9 and 0719 use Back, Start and Guide. Xbox One/Series uses View, Menu and Xbox, with LB/RB, LT/RT and left/right stick names. The latter family accepts 02d1, 02dd, 02e3, 02ea, 0b00, 0b12, 02fd, 0b20, 0b13, 0b05 and 0b22. It deliberately does not infer One versus Series from BLE PID 0b13. Microsoft vendor alone never selects the Xbox family. OG Xbox and unsupported third-party devices remain generic.

Fresh research November 30, 2026, opened and checked.
https://github.com/torvalds/linux/blob/master/drivers/input/joystick/xpad.c
https://lkml.iu.edu/hypermail/linux/kernel/2409.0/00449.html
https://github.com/atar-axis/xpadneo

The hint strip retains existing action semantics. The remote setup legend lists physical button names without claiming extra actions on those keys. Tests are offline production fixtures, not physical input-delivery proof.

DualShock 4 is exact Sony 054c with 05c4, 09cc or 0ba0, from the USB/Bluetooth and wireless-adapter entries in Valve's rules. It uses Cross/Circle/Square/Triangle, SHARE/OPTIONS/PS and L1/R1/L2/R2/L3/R3. DualSense and unknown devices named Wireless Controller do not match. The hint-strip glyphs are simple original Canvas geometry, not font-dependent symbols or imported brand assets; the underlying span text retains spoken button names. This does not change Android A/B/X/Y key interpretation or claim support for a system-reserved PS button.
https://github.com/ValveSoftware/steam-devices/blob/master/60-steam-input.rules

DualShock 3/Sixaxis is exact Sony 054c product 0268, USB or Bluetooth, from the same opened Valve rules. Uses SELECT/START/PS while preserving the same Android face-button actions and original geometric spans as DS4. Does not match Move or Navigation controllers or infer a Sony family from the name. DS3 support is a separate ordered patch after DS4.
