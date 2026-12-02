# Box64 controller

Planned responsibility: build per-game launch profiles using only options supported by the exact Box64 revision bundled in the target Winlator build.

- Do not assume an option exists because another fork or version uses it.
- Record the Box64 revision and validated option set.
- Keep defaults conservative.
- Pass launch configuration through Winlator's existing process-launch mechanism.
- NLEE does not replace Box64 DynaRec.
