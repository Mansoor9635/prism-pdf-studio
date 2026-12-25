"""Unit tests for the GitHub Releases in-place auto-updater."""

from __future__ import annotations

import hashlib
from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest

from prism_pdf.updater import (
    UpdateManager,
    check_for_updates,
    compute_sha256,
    normalize_repo_slug,
    parse_semver,
    select_installer_asset,
    select_sha256_asset,
)


def test_normalize_repo_slug() -> None:
    assert normalize_repo_slug("octocat/prism-pdf") == "octocat/prism-pdf"
    assert normalize_repo_slug("https://github.com/octocat/prism-pdf/") == "octocat/prism-pdf"
    assert normalize_repo_slug("https://github.com/octocat/prism-pdf.git") == "octocat/prism-pdf"
    assert normalize_repo_slug("git@github.com:octocat/prism-pdf.git") == "octocat/prism-pdf"
    assert normalize_repo_slug("not-a-repo") == ""
    assert normalize_repo_slug("") == ""


def test_parse_semver() -> None:
    assert str(parse_semver("v1.2.0")) == "1.2.0"
    assert str(parse_semver("V2.0.1")) == "2.0.1"
    assert parse_semver("1.3.0") > parse_semver("1.2.9")
    assert parse_semver("invalid") is None


def test_select_assets() -> None:
    assets = [
        {"name": "PrismPDF_portable.exe", "browser_download_url": "https://x/portable.exe"},
        {"name": "PrismPDFStudio_Setup_1.2.0.exe", "browser_download_url": "https://x/setup.exe"},
        {"name": "PrismPDFStudio_Setup_1.2.0.exe.sha256", "browser_download_url": "https://x/setup.sha256"},
    ]
    picked = select_installer_asset(assets)
    assert picked is not None and "Setup" in picked["name"]
    sha = select_sha256_asset(assets, picked["name"])
    assert sha is not None and sha["name"].endswith(".sha256")


def test_check_for_updates_unconfigured() -> None:
    with patch("prism_pdf.updater.DEFAULT_GITHUB_REPO", ""):
        res = check_for_updates("", "1.1.0")
    assert res["ok"] is False
    assert res["configured"] is False


def test_check_for_updates_up_to_date() -> None:
    mock_resp = MagicMock(status_code=200, ok=True)
    mock_resp.json.return_value = {
        "tag_name": "v1.1.0",
        "name": "PrismPDF Studio 1.1.0",
        "body": "Initial release",
        "assets": [],
    }
    with patch("prism_pdf.updater.requests.get", return_value=mock_resp):
        res = check_for_updates("owner/repo", "1.1.0")
    assert res["ok"] is True
    assert res["updateAvailable"] is False
    assert res["latestVersion"] == "1.1.0"


def test_check_for_updates_available_with_digest() -> None:
    fake_sha = "a" * 64
    mock_resp = MagicMock(status_code=200, ok=True)
    mock_resp.json.return_value = {
        "tag_name": "v1.2.0",
        "name": "PrismPDF Studio 1.2.0",
        "body": "Faster scrolling",
        "html_url": "https://github.com/owner/repo/releases/tag/v1.2.0",
        "assets": [
            {
                "name": "PrismPDFStudio_Setup_1.2.0.exe",
                "browser_download_url": "https://example.com/setup.exe",
                "url": "https://api.github.com/repos/owner/repo/releases/assets/1",
                "size": 123456,
                "digest": f"sha256:{fake_sha}",
            }
        ],
    }
    with patch("prism_pdf.updater.requests.get", return_value=mock_resp):
        res = check_for_updates("owner/repo", "1.1.0")
    assert res["ok"] is True
    assert res["updateAvailable"] is True
    assert res["hasInstaller"] is True
    assert res["expectedSha256"] == fake_sha


@pytest.mark.parametrize("code", [404, 403])
def test_check_for_updates_http_errors(code: int) -> None:
    mock_resp = MagicMock(status_code=code, ok=False)
    with patch("prism_pdf.updater.requests.get", return_value=mock_resp):
        res = check_for_updates("owner/repo", "1.1.0")
    assert res["ok"] is False
    assert res["configured"] is True


def test_download_installer_sha256_verify_and_mismatch(tmp_path: Path) -> None:
    payload = b"MZ-fake-inno-setup-binary" * 10
    good_sha = hashlib.sha256(payload).hexdigest()
    mgr = UpdateManager(tmp_path)

    def make_stream_resp(data: bytes) -> MagicMock:
        cm = MagicMock()
        r = MagicMock(ok=True)
        r.headers = {"Content-Length": str(len(data))}
        r.raise_for_status.return_value = None
        r.iter_content.return_value = [data]
        cm.__enter__.return_value = r
        cm.__exit__.return_value = False
        return cm

    with patch("prism_pdf.updater.requests.get", return_value=make_stream_resp(payload)):
        out = mgr.download_installer(
            asset_url="https://example.com/setup.exe",
            asset_name="PrismPDFStudio_Setup_1.2.0.exe",
            expected_sha256=good_sha,
        )
    assert out["ok"] is True
    assert out["verified"] is True
    assert compute_sha256(Path(out["path"])) == good_sha

    with patch("prism_pdf.updater.requests.get", return_value=make_stream_resp(payload)):
        with pytest.raises(RuntimeError, match="SHA-256 mismatch"):
            mgr.download_installer(
                asset_url="https://example.com/setup_bad.exe",
                asset_name="PrismPDFStudio_Setup_bad.exe",
                expected_sha256="0" * 64,
            )
    assert not (tmp_path / "PrismPDFStudio_Setup_bad.exe").exists()
    assert not (tmp_path / "PrismPDFStudio_Setup_bad.exe.part").exists()
