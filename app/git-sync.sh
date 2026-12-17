#!/usr/bin/env bash
# Git sync script for MELOFY Android project
# Usage: ./gradlew gitSync (via JavaExec)

set -e

# Change to project root (where .git exists)
cd "$(dirname "$0")/../.." || exit 1

# Check if git repository exists
if [ ! -d .git ]; then
    echo "No git repository found. Initialize one or run from a git repo."
    exit 1
fi

# Get commit message from argument or use default
COMMIT_MSG="${1:-MELOFY auto-sync $(date +%Y-%m-%d %H:%M:%S)}"

# Stage all changes
echo "Staging changes..."
git add .

# Check if there are changes to commit
if ! git diff --cached --quiet; then
    echo "Committing changes..."
    git commit -m "$COMMIT_MSG"
    
    echo "Pushing to origin..."
    git push origin main
    echo "Git sync complete!"
else
    echo "No changes to commit."
fi