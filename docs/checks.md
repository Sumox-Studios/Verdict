# Writing a check

Read [threads.md](threads.md) first. A check extends `Check`, looks at one packet at a time and calls one of these:

- `pass()` if the behaviour is normal
- `fail(details)` if it is suspicious
- neither, if the packet says nothing or the check can't be certain

False positives are worse than missed cheaters. When the state is unknown, when a block is `Blocks.UNKNOWN` or when the
client may not have seen a change yet, a check must not fail.

The `CheckType` describes the check: name, variant, category, description, exemptions and default settings. It is
registered in the `CheckRegistry`. Its ID, like `speed-a`, is used in `config.yml` and in `verdict.bypass.speed-a`.

## From a result to an action

1. **Exemptions.** If one applies, the check doesn't run and forgets its history. The grace time from the config is added
   to every exemption.
2. **Buffer.** Each failure adds 1 and each pass takes away 0.25. Failures only count once the buffer is full, so a single
   lag spike does nothing.
3. **Violation level.** Each failure that counts adds 1. The level drops over time.
4. **Actions.** Alerts, setbacks and punishment commands each start at their own level.

## New checks

New checks are experimental and only send alerts, no matter what the config says. Setbacks and punishments are also off
for the whole server until an admin turns them on.
