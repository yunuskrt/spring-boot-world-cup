# Review Action

1. Read current-feature.md to understand the goals
2. Review all code changes made for this feature (`git diff main`)
3. Check for:
   - ✅ Goals met
   - ❌ Goals missing or incomplete
   - ⚠️ Code quality issues or bugs, against `context/coding-standards.md`
   - ⚡ Concurrency: every shared-state write has an atomic update, version or lock; no read-modify-write races
   - 🕐 Time: no `now()` without the injected `Clock`; boundaries are inclusive or exclusive exactly as the spec says
   - 📜 Contract: endpoints, shapes and error codes match `context/api-contract.md`
   - 📝 Deviations: every departure from the spec is recorded under Notes
   - 🚫 Scope creep (code beyond goals)
4. Confirm `./mvnw verify` passes
5. Final verdict: Ready to complete or needs changes
