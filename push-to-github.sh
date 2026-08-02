#!/bin/bash
# Push ASMR Player project to GitHub
# Usage: ./push-to-github.sh <github-username> <repo-name>
# Example: ./push-to-github.sh pingguozhu071-sys ASMR-Player-Android

set -e

USERNAME=${1:-pingguozhu071-sys}
REPO=${2:-ASMR-Player-Android}

echo "=== ASMR Player GitHub Push Script ==="
echo "User: $USERNAME"
echo "Repo: $REPO"
echo ""

# Check if git is initialized
if [ ! -d .git ]; then
    echo "Initializing git repository..."
    git init
    git add -A
    git commit -m "feat: Enterprise-grade ASMR Player for Android"
fi

# Add remote
echo "Adding remote origin..."
git remote remove origin 2>/dev/null || true
git remote add origin "https://github.com/$USERNAME/$REPO.git"

# Push
echo "Pushing to GitHub..."
git branch -M main
git push -u origin main

echo ""
echo "=== Done! ==="
echo "Repository: https://github.com/$USERNAME/$REPO"
