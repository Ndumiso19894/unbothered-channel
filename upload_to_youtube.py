import os
import sys
import tempfile
from pathlib import Path

from google.auth.transport.requests import Request
from google.oauth2.credentials import Credentials
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload, MediaIoBaseDownload

EXPECTED_CHANNEL_ID = "UCdsKa4l6YB-HMHZkKWAPmvA"
DRIVE_FILE_ID = os.environ.get("DRIVE_FILE_ID", "").strip()
VIDEO_TITLE = os.environ.get("VIDEO_TITLE", "Unbothered2 video").strip()[:100]
VIDEO_DESCRIPTION = os.environ.get("VIDEO_DESCRIPTION", "").strip()
VIDEO_TAGS = [tag.strip() for tag in os.environ.get("VIDEO_TAGS", "").split("|") if tag.strip()][:500]
VIDEO_PRIVACY = os.environ.get("VIDEO_PRIVACY", "private").strip().lower()
SCOPES = [
    "https://www.googleapis.com/auth/drive.readonly",
    "https://www.googleapis.com/auth/youtube.upload",
    "https://www.googleapis.com/auth/youtube.readonly",
]

def required_env(name: str) -> str:
    value = os.environ.get(name)
    if not value:
        raise RuntimeError(f"Required GitHub secret/environment value is missing: {name}")
    return value

def make_credentials() -> Credentials:
    credentials = Credentials(
        token=None,
        refresh_token=required_env("YOUTUBE_REFRESH_TOKEN"),
        token_uri="https://oauth2.googleapis.com/token",
        client_id=required_env("YOUTUBE_CLIENT_ID"),
        client_secret=required_env("YOUTUBE_CLIENT_SECRET"),
        scopes=SCOPES,
    )
    credentials.refresh(Request())
    return credentials

def main() -> None:
    if os.environ.get("VERIFY_ONLY", "").lower() == "true":
        credentials = make_credentials()
        youtube = build("youtube", "v3", credentials=credentials, cache_discovery=False)
        channels = youtube.channels().list(part="id,snippet", mine=True).execute().get("items", [])
        if not any(c.get("id") == EXPECTED_CHANNEL_ID for c in channels):
            raise RuntimeError("Authenticated account does not control the expected Unbothered2 channel.")
        print("AUTH_VERIFIED")
        print(f"Channel ID verified: {EXPECTED_CHANNEL_ID}")
        print("No video was downloaded or uploaded.")
        return

    if not DRIVE_FILE_ID:
        raise RuntimeError("DRIVE_FILE_ID input is required.")
    if VIDEO_PRIVACY not in {"private", "unlisted", "public"}:
        raise RuntimeError("VIDEO_PRIVACY must be private, unlisted, or public.")

    credentials = make_credentials()
    drive = build("drive", "v3", credentials=credentials, cache_discovery=False)
    youtube = build("youtube", "v3", credentials=credentials, cache_discovery=False)

    channels = youtube.channels().list(part="id,snippet", mine=True).execute().get("items", [])
    matching = [c for c in channels if c.get("id") == EXPECTED_CHANNEL_ID]
    if not matching:
        found = ", ".join(c.get("id", "unknown") for c in channels) or "none"
        raise RuntimeError(f"Wrong YouTube channel. Expected {EXPECTED_CHANNEL_ID}; found {found}. No upload made.")

    metadata = drive.files().get(fileId=DRIVE_FILE_ID, fields="id,name,mimeType,size").execute()
    if not metadata.get("mimeType", "").startswith("video/"):
        raise RuntimeError(f"Drive file is not a video: {metadata.get('mimeType')}")
    filename = metadata.get("name", "unbothered-video.mp4")

    with tempfile.TemporaryDirectory() as temp_dir:
        video_path = Path(temp_dir) / Path(filename).name
        request = drive.files().get_media(fileId=DRIVE_FILE_ID)
        with video_path.open("wb") as output:
            downloader = MediaIoBaseDownload(output, request, chunksize=8 * 1024 * 1024)
            done = False
            while not done:
                status, done = downloader.next_chunk()
                if status:
                    print(f"Drive download: {int(status.progress() * 100)}%")
        size = video_path.stat().st_size
        if size < 1_000_000:
            raise RuntimeError(f"Downloaded file is unexpectedly small ({size:,} bytes); refusing upload.")

        body = {
            "snippet": {
                "title": VIDEO_TITLE,
                "description": VIDEO_DESCRIPTION,
                "tags": VIDEO_TAGS,
                "categoryId": "22",
            },
            "status": {
                "privacyStatus": VIDEO_PRIVACY,
                "selfDeclaredMadeForKids": False,
            },
        }
        media = MediaFileUpload(str(video_path), mimetype=metadata.get("mimeType", "video/mp4"),
                                chunksize=8 * 1024 * 1024, resumable=True)
        upload = youtube.videos().insert(part="snippet,status", body=body, media_body=media)
        response = None
        while response is None:
            status, response = upload.next_chunk()
            if status:
                print(f"YouTube upload: {int(status.progress() * 100)}%")

        video_id = response.get("id")
        uploaded_channel_id = response.get("snippet", {}).get("channelId")
        privacy = response.get("status", {}).get("privacyStatus")
        if not video_id or uploaded_channel_id != EXPECTED_CHANNEL_ID or privacy != VIDEO_PRIVACY:
            raise RuntimeError("Upload response failed channel/privacy verification. Check Studio before proceeding.")
        print("UPLOAD_CONFIRMED")
        print(f"Video ID: {video_id}")
        print(f"Channel ID verified: {uploaded_channel_id}")
        print(f"Privacy: {privacy}")
        print(f"Video URL: https://www.youtube.com/watch?v={video_id}")

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(f"ERROR: {type(exc).__name__}: {exc}", file=sys.stderr)
        raise
