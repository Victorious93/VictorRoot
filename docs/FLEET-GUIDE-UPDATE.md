# VictorRoot · Fleet Guide handbook update

Victorious <Victorious93@users.noreply.github.com>

For the 0.14.0 preview, open **System Center → Superuser → Block both diagnostics** to revoke the local timers and prevent new UID checks and module scans. Blocks survive restart. Unblock each action separately. Existing commands and other apps' root permissions are unaffected.

Open **Root installer → Run recovery self-test** to practice without a ROM. The test uses disposable sample data, requires no root access and never touches a partition. A pass covers local file processing only. Keep a separate trusted original off the device.

### Verify a rules backup

Choose **Export rules** under Superuser and save a new copy. Wait for **Saved and verified the exported rules.** VictorRoot closes and reopens the document to check its exact contents. If the provider cannot read it back or the contents differ, keep your previous copy and try another location. This check covers the saved snapshot only. Review the rules again before importing.
