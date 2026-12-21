# Owner-directed verification checklist

This is an optional reference for the owner when choosing to verify a meaningful checkpoint, investigate a reported bug or prepare a release. **Claude Code must not run this checklist or its build/test commands.** Do not run full-suite checks after every edit or repeatedly retest unchanged features.

## Owner-only build

```bash
cd plugin && mvn -B -q verify
```

Choose when to run it. Claude records only the result the owner reports. A green Maven result does not verify a live Paper server, Discord permissions, rate-limit behavior or production data migration.

## Suggested checks at a meaningful checkpoint

Select only the areas changed since the previous owner verification.

### Install and startup

- Use a backup or disposable server before schema/config migrations.
- Confirm startup on the declared Paper target and that configuration errors are actionable.
- Confirm a missing/invalid Discord token does not crash the Minecraft server.
- Confirm embedded bot online/offline behavior is understood.

### Toggle behavior

- Disable one changed module and confirm its commands/handlers/listeners/tasks stop responding.
- Confirm unrelated modules remain available.
- Confirm disabling retains data and re-enabling restores access.
- Preview a profile and confirm no setting is applied before owner confirmation.

### Economy and item safety

- Sample transfers/trades/shops with insufficient balance, full inventory, disconnect and timeout.
- Confirm transactions complete once or roll back; no duplication or loss.
- Verify permissions and ledger/audit records.

### Minecraft and Discord permissions

- Test both allowed and denied actors.
- Re-check permission after a menu opens and before the protected action executes.
- Test offline/missing targets, stale components, unauthorized clicks and role hierarchy.
- Confirm private responses stay private and public announcements are opt-in/configured.

### Cross-platform flows

- Test linked/unlinked accounts, relink/unlink, offline Minecraft state and Discord outage.
- Confirm actions resolve linked identity, check permissions in the target system and create an audit record.

### Release readiness

- Confirm the exact commit/tag and reviewed PRs.
- Review config/database migration notes and backup/rollback instructions.
- Confirm local Maven or manually dispatched CI evidence and any required live test evidence.
- Check the release workflow is manually invoked with the exact version and explicit confirmation.

## Evidence vocabulary

Use `BUILD_LOG.md` for owner-reported local Maven results. Record GitHub Actions CI separately. Use `FEATURE_AUDIT.md` for detailed per-feature evidence only when needed. Do not label an implementation `Live verified` unless the owner has actually performed the relevant live check and reported it.
