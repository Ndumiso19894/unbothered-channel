# Unbothered Android app

Native Android starter for the Unbothered video toolkit.

## Independent tools
- YouTube upload
- Facebook video upload
- Facebook Reels
- Thumbnail creation
- Privacy settings

## Current implementation
This first Android shell provides the branded navigation, Drive-link input, local video selection and duration reading, and a YouTube privacy selector. It does not yet transmit videos or publish to either platform.

## Required integrations before publishing works
- Secure backend endpoint for Drive download and YouTube resumable upload, using the existing YouTube OAuth refresh-token secrets. Never place refresh tokens or client secrets in the APK.
- Meta developer app, Facebook Login, Page/user authorization and Graph API publishing permissions for standard video and Reels.
- Server-side validation of selected privacy/audience before publishing.
- Thumbnail frame extraction and image export.
- Facebook Reels duration and format validation against Meta's current limits; never silently shorten the source clip.

YouTube privacy options: Private, Unlisted, Public. The app should default to Private.
