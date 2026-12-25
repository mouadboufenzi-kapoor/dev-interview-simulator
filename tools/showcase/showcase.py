import argparse
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

CANDIDATES_PER_POSITION = 100
APPLY_BATCH_SIZE = 40
REQUIRED_ENV_KEYS = ("API_URL", "ADMIN_USERNAME", "ADMIN_PASSWORD")


def read_env(env_path):
    values = {}
    for raw_line in Path(env_path).read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip().strip('"').strip("'")
    missing = [key for key in REQUIRED_ENV_KEYS if not values.get(key)]
    if missing:
        raise ValueError("Variables manquantes dans le fichier .env : " + ", ".join(missing))
    return values


def call_api(api_url, method, path, token=None, body=None, query=None):
    url = api_url.rstrip("/") + path
    if query:
        url += "?" + urllib.parse.urlencode(query)
    data = None if body is None else json.dumps(body).encode("utf-8")
    headers = {"Accept": "application/json"}
    if data is not None:
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"HTTP {error.code} sur {path} : {detail}") from None


def login(env):
    response = call_api(
        env["API_URL"],
        "POST",
        "/auth/login",
        body={"usernameOrEmail": env["ADMIN_USERNAME"], "password": env["ADMIN_PASSWORD"]},
    )
    token = response.get("token")
    if not token:
        raise RuntimeError("Connexion administrateur refusée.")
    return token


def find_profile_id(api_url, token, profile_code):
    profiles = call_api(api_url, "GET", "/admin/profiles", token=token)
    for profile in profiles:
        if profile.get("code") == profile_code:
            return profile.get("id")
    raise RuntimeError(f"Profil introuvable : {profile_code}")


def export_position(env, token, profile_id, profile_code, position, folder):
    display_order = position["displayOrder"]
    payload = call_api(
        env["API_URL"],
        "GET",
        "/admin/placement/showcase/candidates",
        token=token,
        query={
            "profileId": profile_id,
            "displayOrder": display_order,
            "count": CANDIDATES_PER_POSITION,
        },
    )
    target = folder / f"{profile_code}-{display_order}-source.json"
    target.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")
    count = len(payload.get("candidates", []))
    print(f"{target.name} : {count} question(s)")


def export_command(env_path, profile_code, folder):
    env = read_env(env_path)
    token = login(env)
    profile_id = find_profile_id(env["API_URL"], token, profile_code)
    positions = call_api(
        env["API_URL"],
        "GET",
        f"/admin/profiles/{profile_id}/placement-positions",
        token=token,
    ).get("positions", [])
    target_folder = Path(folder)
    target_folder.mkdir(parents=True, exist_ok=True)
    for position in sorted(positions, key=lambda item: item["displayOrder"]):
        export_position(env, token, profile_id, profile_code, position, target_folder)


def read_short_items(path):
    data = json.loads(path.read_text(encoding="utf-8"))
    raw_items = data.get("items", []) if isinstance(data, dict) else data
    items = []
    for raw in raw_items:
        options = [
            {"displayOrder": option["displayOrder"], "content": option["content"]}
            for option in raw.get("options", [])
        ]
        items.append({
            "challengeId": raw.get("challengeId", raw.get("id")),
            "context": raw.get("context"),
            "question": raw.get("question"),
            "explanation": raw.get("explanation"),
            "options": options,
        })
    return items


def apply_file(env, token, path):
    items = read_short_items(path)
    applied = 0
    skipped = []
    for start in range(0, len(items), APPLY_BATCH_SIZE):
        batch = items[start:start + APPLY_BATCH_SIZE]
        result = call_api(
            env["API_URL"],
            "POST",
            "/admin/placement/showcase/apply",
            token=token,
            body={"items": batch},
        )
        applied += result.get("applied", 0)
        skipped.extend(result.get("skipped", []))
    print(f"{path.name} : {applied} appliquée(s), {len(skipped)} ignorée(s)")
    for entry in skipped:
        print(f"  - {entry.get('challengeId')} : {entry.get('reason')}")
    return applied, len(skipped)


def apply_command(env_path, folder):
    env = read_env(env_path)
    token = login(env)
    files = sorted(Path(folder).glob("*-short.json"))
    if not files:
        print("Aucun fichier *-short.json.")
        return
    total_applied = 0
    total_skipped = 0
    for path in files:
        applied, skipped = apply_file(env, token, path)
        total_applied += applied
        total_skipped += skipped
    print(f"Total : {total_applied} appliquée(s), {total_skipped} ignorée(s)")


def build_parser():
    parser = argparse.ArgumentParser(description="Export et application des questions vitrine.")
    subparsers = parser.add_subparsers(dest="command", required=True)
    export_parser = subparsers.add_parser("export")
    export_parser.add_argument("env")
    export_parser.add_argument("profile_code")
    export_parser.add_argument("folder")
    apply_parser = subparsers.add_parser("apply")
    apply_parser.add_argument("env")
    apply_parser.add_argument("folder")
    return parser


def main():
    args = build_parser().parse_args()
    try:
        if args.command == "export":
            export_command(args.env, args.profile_code, args.folder)
        else:
            apply_command(args.env, args.folder)
    except (ValueError, RuntimeError, OSError) as error:
        print(f"Erreur : {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
