import os
import sys
import tempfile
from pathlib import Path

from google.auth.transport.requests import Request
from google.oauth2.credentials import Credentials
from googleapiclient.discovery import build
from googleapiclient.http import MediaFileUpload, MediaIoBaseDownload

DRIVE_FILE_ID = "1fyD9_nlakiPsjnrhNdUMEIxgwQAYJKV0"
EXPECTED_CHANNEL_ID = "UCls2mjOLhXd1nvt0MdsprAg"
VIDEO_FILENAME = "One Year Underwater - Month by Month (480p test v2).mp4"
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
    credentials = make_credentials()
    drive = build("drive", "v3", credentials=credentials, cache_discovery=False)
    youtube = build("youtube", "v3", credentials=credentials, cache_discovery=False)

    # Fail closed unless the OAuth account resolves to the exact intended channel.
    channel_response = youtube.channels().list(part="id,snippet", mine=True).execute()
    channels = channel_response.get("items", [])
    matching = [channel for channel in channels if channel.get("id") == EXPECTED_CHANNEL_ID]
    if not matching:
        found = ", ".join(channel.get("id", "unknown") for channel in channels) or "none"
        raise RuntimeError(
            "Authenticated Google account does not have the expected Unbothered channel. "
            f"Expected {EXPECTED_CHANNEL_ID}; API returned channel ID(s): {found}. "
            "No video was uploaded."
        )

    if os.environ.get("VERIFY_ONLY", "").lower() == "true":
        print("AUTH_VERIFIED")
        print(f"Channel ID verified: {EXPECTED_CHANNEL_ID}")
        print("No video was downloaded or uploaded.")
        return

    with tempfile.TemporaryDirectory() as temp_dir:
        video_path = Path(temp_dir) / VIDEO_FILENAME
        request = drive.files().get_media(fileId=DRIVE_FILE_ID)
        with video_path.open("wb") as output:
            downloader = MediaIoBaseDownload(output, request, chunksize=8 * 1024 * 1024)
            done = False
            while not done:
                status, done = downloader.next_chunk()
                if status:
                    print(f"Drive download: {int(status.progress() * 100)}%")

        size = video_path.stat().st_size
        if not (30_000_000 <= size <= 40_000_000):
            raise RuntimeError(
                f"Downloaded file size was unexpected ({size:,} bytes); refusing to upload."
            )

        body = {
            "snippet": {
                "title": Path(VIDEO_FILENAME).stem,
                "description": "",
                "categoryId": "22",
            },
            "status": {
                "privacyStatus": "private",
                "selfDeclaredMadeForKids": False,
            },
        }
        media = MediaFileUpload(
            str(video_path),
            mimetype="video/mp4",
            chunksize=8 * 1024 * 1024,
            resumable=True,
        )
        upload = youtube.videos().insert(
            part="snippet,status",
            body=body,
            media_body=media,
        )

        response = None
        while response is None:
            status, response = upload.next_chunk()
            if status:
                print(f"YouTube upload: {int(status.progress() * 100)}%")

        video_id = response.get("id")
        uploaded_channel_id = response.get("snippet", {}).get("channelId")
        privacy = response.get("status", {}).get("privacyStatus")

        if not video_id or uploaded_channel_id != EXPECTED_CHANNEL_ID or privacy != "private":
            raise RuntimeError(
                "Upload response did not match the required channel/privacy checks. "
                "Check YouTube Studio before taking further action."
            )

        print("UPLOAD_CONFIRMED")
        print(f"Video ID: {video_id}")
        print(f"Channel ID verified: {uploaded_channel_id}")
        print(f"Privacy: {privacy}")


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        # Never print environment variables, access tokens, refresh tokens, or client secrets.
        print(f"ERROR: {type(exc).__name__}: {exc}", file=sys.stderr)
        raise
