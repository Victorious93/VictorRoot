# VictorRoot · Fleet Guide handbook update

Victorious <Victorious93@users.noreply.github.com>

For the 0.13.0 preview, open **System Center → Superuser → Block both diagnostics** to revoke the local timers and prevent new UID checks and module scans. Blocks survive restart. Unblock each action separately. Existing commands and other apps' root permissions are unaffected.

Open **Root installer → Run recovery self-test** to practice without a ROM. The test uses disposable sample data, requires no root access and never touches a partition. A pass covers local file processing only. Keep a separate trusted original off the device.
