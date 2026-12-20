## 6. Phone side and install

Everything on the phone side runs in **Termux** (the Android side) or in **Debian** (Termux's proot-distro container, or chroot-distro on a rooted phone). The scripts in `phone/` are shell/Python files; most are copied into Termux's `~/bin` or into Debian's `/root/.hermes/scripts`.

#### Native Termux mode

Hermes may also be installed natively in Termux (no Debian container). `~/.hermes-mobile/distro` can be `native`, `proot` or `chroot`; a running `hermes-debian` that answers `--which native` selects native mode when no marker exists. `phone/install.sh` and `phone/bootstrap.sh` keep a `native` marker, skip the distro package/rootfs/Hermes-install sections and never copy a distro wrapper over `~/bin/hermes-debian`. `phone/hermes-services` has a native branch that starts `hermes dashboard` from `$PREFIX/bin` and uses `$PREFIX/lib/hermes-agent/venv/bin/python` for the memory sync and cron ticker. The plugin must have home-relative paths (no `/root` defaults) for this mode.

`phone-access.sh` only (re)installs `rish` when it is missing or not executable; set `HM_FORCE_RISH=1` to replace a working one. A build exported from Shizuku+ is required by that server; the stock 13.6.0 `rish` times out against it. The app keeper (`keep_app`) doubles its sleep after the third consecutive failed start from 300 s to at most 1800 s and resets on a verified connect. `sshd` starts only with `HM_SSHD=1` or a `~/.hermes-mobile/sshd` marker, instead of on every boot. On native installs, `/root/...` paths reported by tools are mapped to the Termux home rather than a non-existent proot rootfs.
