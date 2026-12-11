# Complete Action

1. Run `./mvnw verify`. If it fails, stop and report — do not commit
2. Reset current-feature.md:
   - Change H1 back to `# Current Feature`
   - Clear Goals and Notes sections (keep placeholder comments)
   - Add feature summary to the END of History (max 75 characters)
3. Stage all changes and commit with a descriptive conventional message
4. Switch to main and merge the feature branch (no push yet)
5. Delete the local feature branch
6. Push main to origin ONCE (single push with all changes)
7. If feature branch was previously pushed, delete it from origin
