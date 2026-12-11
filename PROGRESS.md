# Project progress

## Current status

- The Android app can enumerate multiple original Joy-Cons through Android raw HID and display their motion reports.
- Fast-mode Just Dance pairing works; each Joy-Con maintains its own console connection.
- Motion scoring is implemented: the app parses three accelerometer samples per Joy-Con report and sends timestamped scoring batches when the game enables scoring.
- The console IP survives device rotation, and the app includes a Software Credits page.
- In-game motion/scoring behavior still needs validation. Controller button/navigation commands are not implemented.

## Next

- Validate motion scoring during a Just Dance session, including behavior with both Joy-Cons connected.
- Use test results to tune motion scaling, timing, or message handling if needed.
- Implement controller button/navigation input after scoring is verified.
