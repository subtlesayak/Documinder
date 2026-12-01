# Decisions

## Baseline storage

Room persists opaque document identifiers and AES-256-GCM encrypted payloads. Encrypt grouping fields such as categories and expiry dates with the rest of each record. Sorting and searching happen in memory.

## Local reminders

Schedule expiry offsets at local wall time, with inexact alarms and WorkManager reconciliation. Accept Android battery and permission constraints. Use generic notification text.

## Licensing

License original project code under Apache-2.0. Use references for architectural context and verify upstream terms before adding dependencies or code.
