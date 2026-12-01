# Documinder development

- Work in the existing Documinder project checkout.
- Keep sensitive data local. Use synthetic fixtures and keep private paths and personal details out of anything sent online.
- Keep recognition, document rules, reminder logic and vault access independent of Compose.
- Run Android assembly, local unit tests and lint at each milestone. Verify privacy permissions from the packaged manifest.
- Preserve existing Room data and encrypted payload compatibility. Check in schema exports and test migrations when the schema changes.
- Record new runtime dependencies and upstream terms before shipping them.
