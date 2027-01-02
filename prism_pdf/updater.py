"""In-app GitHub Releases updater with semver comparison, SHA-256 verification, and in-place upgrade."""

from __future__ import annotations

import hashlib
import os
import re
import subprocess
import sys
import threading
from pathlib import Path
from typing import Any, Callable

import requests
from packaging.version import InvalidVersion, Version

from . import APP_NAME, APP_VERSION, DEFAULT_GITHUB_REPO

ProgressCb = Callable[[int, str], None]

GITHUB_REPO_RE = re.compile(r"^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")


def normalize_repo_slug(raw: str | None) -> str:
    """Normalize 'owner/repo' or full 'https://github.com/owner/repo(.git)' URLs."""
    s = (raw or "").strip()
    if not s:
        return ""
    s = re.sub(r"^https?://(www\.)?github\.com/", "", s, flags=re.IGNORECASE)
    s = re.sub(r"^git@github\.com:", "", s, flags=re.IGNORECASE)
    s = s.rstrip("/").removesuffix(".git").strip()
    if GITHUB_REPO_RE.match(s):
        return s
    return ""


def parse_semver(raw: str | None) -> Version | None:
    s = (raw or "").strip().lstrip("vV")
    if not s:
        return None
    try:
        return Version(s)
    except InvalidVersion:
        m = re.search(r"(\d+\.\d+(?:\.\d+)?)", s)
        if not m:
            return None
        try:
            return Version(m.group(1))
        except InvalidVersion:
            return None


def _headers(token: str | None = None) -> dict[str, str]:
    h = {
        "Accept": "application/vnd.github+json",
        "User-Agent": f"PrismPDF-Studio/{APP_VERSION}",
    }
    if token and token.strip():
        h["Authorization"] = f"Bearer {token.strip()}"
    return h


def select_installer_asset(assets: list[dict[str, Any]]) -> dict[str, Any] | None:
    """Pick the best Windows Setup installer asset from a GitHub Release."""
    exes = [a for a in assets if str(a.get("name", "")).lower().endswith(".exe")]
    if not exes:
        return None
    for a in exes:
        nm = str(a.get("name", "")).lower()
        if "setup" in nm or "installer" in nm:
            return a
    return exes[0]


def select_sha256_asset(assets: list[dict[str, Any]], exe_name: str) -> dict[str, Any] | None:
    """Find a matching .sha256 checksum asset for an installer exe."""
    exe_low = exe_name.lower()
    for a in assets:
        nm = str(a.get("name", "")).lower()
        if nm == f"{exe_low}.sha256" or (nm.endswith(".sha256") and exe_low.replace(".exe", "") in nm):
            return a
    for a in assets:
        if str(a.get("name", "")).lower() in {"sha256sums.txt", "checksums.txt"}:
            return a
    return None


def _extract_expected_sha256(
    asset: dict[str, Any],
    assets: list[dict[str, Any]],
    token: str | None = None,
) -> str | None:
    # GitHub Releases API sometimes exposes "digest": "sha256:<hex>"
    digest = str(asset.get("digest") or "").strip().lower()
    if digest.startswith("sha256:") and len(digest) == 71:
        return digest.split("sha256:", 1)[1]

    sha_asset = select_sha256_asset(assets, str(asset.get("name", "")))
    if sha_asset and sha_asset.get("browser_download_url"):
        try:
            r = requests.get(
                sha_asset["browser_download_url"],
                headers=_headers(token),
                timeout=15,
            )
            if r.ok:
                exe_name = str(asset.get("name", "")).lower()
                for line in r.text.splitlines():
                    line = line.strip()
                    m = re.match(r"^([0-9a-fA-F]{64})(?:\s+\*?(.+))?$", line)
                    if m:
                        if not m.group(2) or exe_name in m.group(2).lower():
                            return m.group(1).lower()
        except Exception:
            pass
    return None


def compute_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest().lower()


def check_for_updates(
    repo_raw: str | None = None,
    current_version: str = APP_VERSION,
    token: str | None = None,
    include_prerelease: bool = False,
    timeout: float = 12.0,
) -> dict[str, Any]:
    """Check GitHub Releases for a newer version of PrismPDF Studio."""
    repo = normalize_repo_slug(repo_raw or DEFAULT_GITHUB_REPO)
    if not repo:
        return {
            "ok": False,
            "configured": False,
            "currentVersion": current_version,
            "error": "No GitHub repository configured yet. Enter owner/repo (e.g. yourname/prism-pdf-studio) in Update Settings.",
        }

    url = f"https://api.github.com/repos/{repo}/releases" if include_prerelease else f"https://api.github.com/repos/{repo}/releases/latest"
    try:
        resp = requests.get(url, headers=_headers(token), timeout=timeout)
    except requests.RequestException as exc:
        return {
            "ok": False,
            "configured": True,
            "repo": repo,
            "currentVersion": current_version,
            "error": f"Could not reach GitHub ({exc.__class__.__name__}). Check your internet connection.",
        }

    if resp.status_code == 404:
        return {
            "ok": False,
            "configured": True,
            "repo": repo,
            "currentVersion": current_version,
            "error": f"No published releases found at github.com/{repo}. Push a release tag (e.g. v1.2.0) to publish one.",
        }
    if resp.status_code in {401, 403}:
        return {
            "ok": False,
            "configured": True,
            "repo": repo,
            "currentVersion": current_version,
            "error": "GitHub API access denied or rate-limited. Add a personal access token if this repository is private.",
        }
    if not resp.ok:
        return {
            "ok": False,
            "configured": True,
            "repo": repo,
            "currentVersion": current_version,
            "error": f"GitHub returned HTTP {resp.status_code}.",
        }

    data = resp.json()
    if isinstance(data, list):
        candidates = [
            r for r in data
            if isinstance(r, dict) and not r.get("draft") and (include_prerelease or not r.get("prerelease"))
        ]
    elif isinstance(data, dict):
        candidates = [data]
    else:
        candidates = []

    if not candidates:
        return {
            "ok": True,
            "configured": True,
            "repo": repo,
            "currentVersion": current_version,
            "updateAvailable": False,
            "message": "No releases published yet.",
        }

    # Pick the newest release that actually ships a Windows .exe installer so
    # Android-only releases (e.g. APK-only tags in the same repo) never prompt Windows users.
    rel = candidates[0]
    installer = select_installer_asset(rel.get("assets") or [])
    if installer is None and not isinstance(data, list):
        try:
            list_resp = requests.get(
                f"https://api.github.com/repos/{repo}/releases?per_page=20",
                headers=_headers(token),
                timeout=timeout,
            )
            if list_resp.ok and isinstance(list_resp.json(), list):
                win_candidates = [
                    r for r in list_resp.json()
                    if isinstance(r, dict)
                    and not r.get("draft")
                    and (include_prerelease or not r.get("prerelease"))
                    and select_installer_asset(r.get("assets") or []) is not None
                ]
                if win_candidates:
                    rel = win_candidates[0]
                    installer = select_installer_asset(rel.get("assets") or [])
        except requests.RequestException:
            pass
    elif installer is None:
        for cand in candidates:
            cand_inst = select_installer_asset(cand.get("assets") or [])
            if cand_inst is not None:
                rel = cand
                installer = cand_inst
                break

    tag = str(rel.get("tag_name") or rel.get("name") or "")
    cur_v = parse_semver(current_version)
    latest_v = parse_semver(tag)
    update_available = bool(cur_v and latest_v and latest_v > cur_v and installer is not None)

    assets = rel.get("assets") or []
    expected_sha = _extract_expected_sha256(installer, assets, token) if (installer and update_available) else None

    return {
        "ok": True,
        "configured": True,
        "repo": repo,
        "currentVersion": current_version,
        "latestVersion": str(latest_v) if latest_v else tag,
        "tagName": tag,
        "releaseName": str(rel.get("name") or tag),
        "notes": str(rel.get("body") or "").strip(),
        "publishedAt": str(rel.get("published_at") or ""),
        "htmlUrl": str(rel.get("html_url") or f"https://github.com/{repo}/releases"),
        "updateAvailable": update_available,
        "hasInstaller": bool(installer),
        "assetName": installer.get("name") if installer else "",
        "assetUrl": installer.get("browser_download_url") if installer else "",
        "assetApiUrl": installer.get("url") if installer else "",
        "assetSize": int(installer.get("size") or 0) if installer else 0,
        "expectedSha256": expected_sha,
    }


class UpdateManager:
    """Downloads verified GitHub release installers and runs silent in-place upgrades."""

    def __init__(self, updates_dir: Path) -> None:
        self.updates_dir = updates_dir
        self.updates_dir.mkdir(parents=True, exist_ok=True)
        self._cancel_event = threading.Event()
        self._lock = threading.Lock()
        self.last_downloaded: Path | None = None

    def cancel(self) -> None:
        self._cancel_event.set()

    def download_installer(
        self,
        asset_url: str,
        asset_name: str,
        expected_sha256: str | None = None,
        token: str | None = None,
        asset_api_url: str | None = None,
        progress: ProgressCb = lambda _p, _m: None,
    ) -> dict[str, Any]:
        self._cancel_event.clear()
        safe_name = Path(asset_name or "PrismPDFStudio_Setup.exe").name
        if not safe_name.lower().endswith(".exe"):
            raise ValueError("Update asset is not a Windows installer (.exe).")

        target = self.updates_dir / safe_name
        part = self.updates_dir / f"{safe_name}.part"

        dl_url = asset_api_url if (token and asset_api_url) else asset_url
        hdrs = _headers(token)
        if token and asset_api_url:
            hdrs["Accept"] = "application/octet-stream"

        progress(0, f"Connecting to download {safe_name}...")
        try:
            with requests.get(dl_url, headers=hdrs, stream=True, timeout=30) as resp:
                resp.raise_for_status()
                total = int(resp.headers.get("Content-Length") or 0)
                downloaded = 0
                hasher = hashlib.sha256()
                with part.open("wb") as f:
                    for chunk in resp.iter_content(chunk_size=256 * 1024):
                        if self._cancel_event.is_set():
                            part.unlink(missing_ok=True)
                            return {"ok": False, "cancelled": True, "error": "Download cancelled."}
                        if not chunk:
                            continue
                        f.write(chunk)
                        hasher.update(chunk)
                        downloaded += len(chunk)
                        pct = int(min(96, (downloaded / total) * 96)) if total > 0 else 50
                        mb_done = downloaded / (1024 * 1024)
                        mb_tot = total / (1024 * 1024) if total > 0 else 0
                        msg = f"Downloading {mb_done:.1f} / {mb_tot:.1f} MB..." if mb_tot else f"Downloading {mb_done:.1f} MB..."
                        progress(pct, msg)

            actual_sha = hasher.hexdigest().lower()
            if expected_sha256 and actual_sha != expected_sha256.lower():
                part.unlink(missing_ok=True)
                raise ValueError("Checksum verification failed (SHA-256 mismatch). Download discarded for safety.")

            if target.exists():
                target.unlink(missing_ok=True)
            part.replace(target)
            with self._lock:
                self.last_downloaded = target
            progress(100, "Verified and ready to install.")
            return {
                "ok": True,
                "path": str(target),
                "sha256": actual_sha,
                "verified": bool(expected_sha256),
                "sizeBytes": target.stat().st_size,
            }
        except Exception as exc:
            part.unlink(missing_ok=True)
            raise RuntimeError(f"Update download failed: {exc}") from exc

    def launch_in_place_installer(self, installer_path: str | Path) -> bool:
        """Launch the Inno Setup installer in silent upgrade mode and detach cleanly."""
        p = Path(installer_path)
        if not p.exists() or p.suffix.lower() != ".exe":
            raise FileNotFoundError("Downloaded installer not found.")

        if sys.platform != "win32":
            return False

        # Inno Setup updates the existing AppId install directory in-place without uninstalling.
        # /CLOSEAPPLICATIONS asks Windows Restart Manager to close PrismPDF Studio cleanly.
        # /RESTARTAPPLICATIONS automatically relaunches the upgraded app when finished.
        args = [
            str(p.resolve()),
            "/SILENT",
            "/SUPPRESSMSGBOXES",
            "/CLOSEAPPLICATIONS",
            "/RESTARTAPPLICATIONS",
            "/NORESTART",
        ]
        # Preserve current install directory if running as a packaged executable
        if getattr(sys, "frozen", False):
            install_dir = Path(sys.executable).resolve().parent
            args.append(f"/DIR={install_dir}")

        flags = subprocess.DETACHED_PROCESS | subprocess.CREATE_NEW_PROCESS_GROUP
        subprocess.Popen(args, creationflags=flags, close_fds=True)
        return True
