Files visibility

File Manager Settings adds Show hidden files and disks, default off. This is a display preference only, not storage permission or a security root filter. Unfiltered canonical storage candidates remain the operation/provider boundary. No Control Panel restructure is included.

Off hides dot-prefixed folder entries and roots with no readable file or folder. Empty internal, SD and USB storage have no exception. A readable dotfile counts as real root content but remains hidden in the folder listing while off. Dot and dotdot never count. On shows dotfiles and otherwise filtered empty/inaccessible candidate roots; Android permissions are unchanged.

Root probes distinguish content, empty and inaccessible (unreadable, null listing or SecurityException). Probes run on the existing Files IO worker, inspect one level, never recurse and stop after the first readable file/folder. listFiles may allocate a full immediate-directory array, so this is not a constant-memory filesystem enumeration. No persistent cache can leave mounted volumes stale. Every Files refresh re-evaluates; protected mount/unmount/remove/eject broadcasts and host resume refresh. Attached pages observe the preference and refresh immediately; old IO publications are generation-guarded. Detached pages unregister listeners and cannot publish old work.
