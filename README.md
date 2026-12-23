# Unbothered

Project repository for the **Unbothered** YouTube channel.

Channel: https://www.youtube.com/@Unbothered-d9c

## Purpose

This repository will hold the channel's supporting project files, upload tools, documentation, and automation as they are developed.

## Planned structure

- `docs/` — channel and workflow documentation
- `scripts/` — helper scripts for preparing and uploading videos
- `.github/workflows/` — GitHub Actions automation, when needed

## Video upload notes

- Upload one video at a time.
- Keep uploads **Private** by default until the owner explicitly chooses another visibility setting.
- Use the YouTube Data API with OAuth authorization for the channel owner.
- Prefer resumable uploads for larger video files.

## Security

- Never commit OAuth client secrets, access tokens, refresh tokens, passwords, API keys, or private configuration files.
- Store credentials in GitHub Actions secrets or another secure secret store.
- Do not put private Google Drive links or personal account information in public commits.

## Status

Initial repository created. Upload automation and channel workflows are not yet configured.
