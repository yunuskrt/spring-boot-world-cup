---
name: cleanup
description: Clean up project housekeeping tasks (add "run" to execute fixes)
argument-hint: run|check
---

Review the codebase for cleanup tasks:

1. Make sure that the history in @context/current-feature.md is in order from oldest to newest
2. Find long comment blocks for a statement (more than 1 line or 75 characters) and Javadoc that only narrates code
3. Find `System.out`, `System.err` and `printStackTrace()` in src/main
4. Find unused imports, private methods, fields and beans
5. Check for stale TODO/FIXME comments
6. Find orphaned/unused classes and files
7. Check that context files match actual project state: versions in `coding-standards.md` § Stack, commands in `CLAUDE.md`, endpoints in `api-contract.md` vs the controllers
8. Check that every key in `application*.properties` and the Docker Compose environment is read by a `@ConfigurationProperties` class or Spring itself, and every required property has a value. If something is missing, tell me.
9. Check that the SQL schema and the JPA entities agree (tables, columns, types, indexes)
10. Find `@SuppressWarnings` and Checkstyle suppressions that might be stale

**Mode: $ARGUMENTS**

If no argument or argument is "check":

- Only report findings, don't modify anything
- List what WOULD be cleaned up

If the argument is "run" or "fix":

- First, report all findings with numbered items
- Then ask: "Which items would you like me to fix? (enter numbers like 1,3,5 or 'all' or 'none')"
- Wait for user response before making any changes
- Only fix the items the user specifies
- Report what you changed
