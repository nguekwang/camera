#!/usr/bin/env bash
# Prints the head commit of the pull request that the checked out commit merged, but only when
# both hold exactly the same files: then what was built and checked for the pull request holds
# for this commit too. Otherwise prints nothing, and says why on stderr.
# Needs GH_TOKEN with contents, actions and pull-requests: read.
repo="$GITHUB_REPOSITORY"
tree=$(git rev-parse "HEAD^{tree}") || exit 0
head=$(gh api "repos/$repo/commits/$GITHUB_SHA/pulls" --jq '.[0].head.sha // empty') || exit 0
if [ -z "$head" ]; then echo "No pull request for this commit." >&2; exit 0; fi
head_tree=$(gh api "repos/$repo/git/commits/$head" --jq '.tree.sha') || exit 0
if [ "$head_tree" != "$tree" ]; then echo "main differs from the pull request." >&2; exit 0; fi
echo "$head"
