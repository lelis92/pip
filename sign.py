#!/usr/bin/env python3
"""Signs releases of the two computer halves. Installed copies take only versions this key signed.

  sign.py key [--passphrase]                 make the signing key, once; prints only its public half
  sign.py public                             print the public key and its id again
  sign.py release TAG hermes|codex --public DIR --mirror DIR
                                             sign what tools/mirror.sh committed in the mirror clone for TAG
  sign.py check [--write FILE]               halves.sh: both statements against what the mirrors really hold
  sign.py served                             release.sh: the live relay serves exactly these statements

The key lives in ~/.config/pip-release/release-key.pem (PIP_RELEASE_KEY elsewhere), outside every repository,
readable only by its owner; this script never prints it. Statements go to relay/public/signed/, next to halves.json.

Before the first signed release: run `sign.py key` once, and once more with --key for a spare kept apart (offline);
put both public keys in KEYS in addon/signed.py, run codex/sync.sh, release that version the usual way. Releases
after it are refused by installed copies unless signed. Keep copies of the key file off this computer (an encrypted
USB stick, a password manager). To replace a key, release a version whose KEYS hold the new one (signed by the old),
then sign with the new one. If the key is lost, sign with the spare and replace the lost one in the next release.
If both are lost, installed copies can only be moved on by hand, as in the READMEs.
"""
import argparse, ast, base64, datetime, getpass, importlib.util, json, os, re, subprocess, sys, tempfile, urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("pip_signed", ROOT / "addon" / "signed.py")
signed = importlib.util.module_from_spec(_spec); _spec.loader.exec_module(signed)

KEY = Path(os.environ.get("PIP_RELEASE_KEY") or Path.home() / ".config" / "pip-release" / "release-key.pem")
OUT = ROOT / "relay" / "public" / "signed"
RELAY = os.environ.get("PIP_RELEASE_RELAY") or "https://pip.arbos.workers.dev"   # the variables are for tests on copies
MIRRORS = {"hermes": os.environ.get("PIP_RELEASE_HERMES") or "https://github.com/lelis92/pip-companion",
           "codex": os.environ.get("PIP_RELEASE_CODEX") or "https://github.com/lelis92/pip-codex"}
# How tools/mirror.sh turns a tag's folder into the mirror: the folder, files the mirror keeps of its own, files left out.
PART = {"hermes": "addon", "codex": "codex"}
KEEP = {"hermes": {".gitignore"}, "codex": set()}
DROP = {"hermes": set(), "codex": {"sync.sh"}}
VERSION_FILE = {"hermes": ("plugin.yaml", r"(?m)^version:\s*([0-9.]+)\s*$"), "codex": ("pyproject.toml", r'(?m)^version = "([0-9.]+)"\s*$')}
KEYS_FILE = {"hermes": "signed.py", "codex": "pip_codex/signed.py"}
INSTALLED = {"hermes": "", "codex": "pip_codex/"}


def fail(why: str):
    sys.exit("sign.py: " + why)


def git(*a: str, binary: bool = False):
    p = subprocess.run(["git", *a], capture_output=True)
    if p.returncode:
        fail("git " + " ".join(a[:4]) + " failed: " + p.stderr.decode(errors="replace").strip()[:300])
    return p.stdout if binary else p.stdout.decode()


# ---- the key

def in_repository(p: Path) -> Path | None:
    for d in [p, *p.parents]:
        if (d / ".git").exists():
            return d
    return None


def make_key(path: Path, passphrase: bool) -> None:
    from cryptography.hazmat.primitives import serialization
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
    path = path.expanduser().absolute()
    if path.exists():
        fail(f"{path} exists already; a key is made once. 'sign.py public' shows its public half")
    if repo := in_repository(path.parent):
        fail(f"{path} would be inside the repository {repo}; keep the key outside every repository")
    words = None
    if passphrase:
        words = getpass.getpass("Passphrase for the key: ").encode()
        if not words or words != getpass.getpass("Again: ").encode():
            fail("the passphrases are empty or differ")
    path.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    key = Ed25519PrivateKey.generate()
    pem = key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8,
                            serialization.BestAvailableEncryption(words) if words else serialization.NoEncryption())
    fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(fd, "wb") as f:
        f.write(pem)
    print(f"Made {path} (only you can read it).")
    show(key)


def load_key(path: Path):
    from cryptography.hazmat.primitives import serialization
    path = path.expanduser().absolute()
    try:
        st = path.stat()
    except OSError:
        fail(f"no key at {path}. Make it once with: sign.py key")
    if os.name == "posix" and (st.st_mode & 0o077 or st.st_uid != os.getuid()):
        fail(f"{path} can be read by others; it must be yours alone (chmod 600)")
    if repo := in_repository(path.parent):
        fail(f"{path} is inside the repository {repo}; move it out")
    data = path.read_bytes()
    words = getpass.getpass("Passphrase for the key: ").encode() if b"ENCRYPTED" in data else None
    try:
        return serialization.load_pem_private_key(data, words)
    except (ValueError, TypeError):
        fail("the key could not be opened (wrong passphrase, or not an Ed25519 key)")


def public_of(key) -> str:
    from cryptography.hazmat.primitives import serialization
    return signed.b64(key.public_key().public_bytes(serialization.Encoding.Raw, serialization.PublicFormat.Raw))


def show(key) -> None:
    pub = public_of(key)
    print(f"Public key: {pub}\nKey id:     {signed.key_id(pub)}\nIn addon/signed.py, KEYS holds it as \"{pub}\".")


# ---- reading a commit

def files_at(repo: Path, rev: str, under: str = "") -> dict[str, tuple[str, str]]:
    out = {}
    for e in git("-C", str(repo), "ls-tree", "-r", "-z", "--full-tree", rev, binary=True).split(b"\0"):
        if e:
            meta, path = e.split(b"\t", 1); mode, _, sha = meta.decode().split(); path = path.decode()
            if path.startswith(under):
                out[path[len(under):]] = (mode, sha)
    return out


def show_file(repo: Path, rev: str, path: str) -> str:
    return git("-C", str(repo), "show", f"{rev}:{path}")


def version_at(repo: Path, rev: str, half: str) -> str:
    name, rx = VERSION_FILE[half]
    m = re.search(rx, show_file(repo, rev, name))
    if not m:
        fail(f"no version in {name} at {rev[:12]}")
    return m.group(1)


def keys_at(repo: Path, rev: str, half: str) -> tuple[str, ...]:
    """KEYS as written in that commit's signed.py, read without running it."""
    if subprocess.run(["git", "-C", str(repo), "cat-file", "-e", f"{rev}:{KEYS_FILE[half]}"], capture_output=True).returncode:
        fail(f"{KEYS_FILE[half]} is missing at {rev[:12]}: that version cannot check signed updates, so nothing after it could be installed")
    for node in ast.parse(show_file(repo, rev, KEYS_FILE[half])).body:
        if isinstance(node, (ast.Assign, ast.AnnAssign)) and any(getattr(t, "id", "") == "KEYS" for t in (node.targets if isinstance(node, ast.Assign) else [node.target])):
            keys = ast.literal_eval(node.value)
            if isinstance(keys, (tuple, list)) and all(isinstance(k, str) for k in keys):
                return tuple(k for k in keys if k)
    fail(f"no KEYS in {KEYS_FILE[half]} at {rev[:12]}")


def newer(a: str, b: str) -> bool:
    n = lambda v: [int(x) for x in re.findall(r"\d+", str(v))[:4]]
    return n(a) > n(b)


def installed(repo: Path, rev: str, half: str) -> str:
    """The digest of what an installation holds: the package folder for the bridge, every file for the add-on."""
    return signed.digest_git(repo, rev, INSTALLED[half]) if INSTALLED[half] else signed.digest_git(repo, rev)


def ledger_path() -> Path:
    return KEY.expanduser().absolute().with_name("sequence.json")


# ---- signing a release

def release(tag: str, half: str, public: Path, mirror: Path, out: Path) -> None:
    key = load_key(KEY); pub = public_of(key)
    if not git("-C", str(public), "tag", "--list", tag).strip():
        fail(f"no tag {tag} in {public}")
    t = git("-C", str(public), "rev-parse", f"refs/tags/{tag}^{{commit}}").strip()
    m = git("-C", str(mirror), "rev-parse", "HEAD^{commit}").strip()
    want = {p: v for p, v in files_at(public, t, PART[half] + "/").items() if p not in DROP[half] and p not in KEEP[half]}
    have = {p: v for p, v in files_at(mirror, m).items() if p not in KEEP[half]}
    if want != have:
        diff = sorted(set(want.items()) ^ set(have.items()))
        fail(f"the mirror's commit {m[:12]} is not {tag}'s {PART[half]}/: " + ", ".join(sorted({p for p, _ in diff}))[:400])
    version, keys = version_at(mirror, m, half), keys_at(mirror, m, half)
    if not keys:
        fail(f"{KEYS_FILE[half]} at {m[:12]} trusts no key: nothing after this release could ever be installed. Put the public key in KEYS first")
    if pub not in keys:
        fail(f"{KEYS_FILE[half]} at {m[:12]} does not trust this key ({signed.key_id(pub)}); releases after it could not be checked")
    path = out / f"{half}.json"; prev = None
    if path.exists():
        try:
            prev = signed.read(path.read_bytes(), half, keys=(*keys, pub))
        except signed.Refused as e:
            fail(f"{path} does not check out ({e}); find out why before signing over it")
        if not newer(version, prev["version"]):
            fail(f"{half} {version} is not newer than the signed {prev['version']}; raise the version first")
    try:
        book = json.loads(ledger_path().read_text(encoding="utf-8"))
    except (OSError, ValueError):
        book = {}
    seq = max(int(book.get(half, 0)), prev["sequence"] if prev else 0) + 1
    fields = {"v": 1, "half": half, "name": signed.NAMES[half], "version": version, "commit": m,
              "files": signed.digest_git(mirror, m), "installed": installed(mirror, m, half),
              "made": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"), "sequence": seq}
    blob = signed.make(fields, key)
    if signed.read(blob, half, keys=keys) != fields:
        fail("the new statement does not read back; nothing was written")
    out.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile("wb", dir=out, delete=False) as f:
        f.write(blob)
    os.replace(f.name, path)
    tmp = ledger_path().with_suffix(".tmp"); tmp.write_text(json.dumps(book | {half: seq}), encoding="utf-8"); os.chmod(tmp, 0o600); os.replace(tmp, ledger_path())
    print(f"Signed {signed.NAMES[half]} {version} at {m[:12]} (number {seq}, key {signed.key_id(pub)}) into {path.relative_to(ROOT) if path.is_relative_to(ROOT) else path}.")
    for p in sorted(KEEP[half] & set(files_at(mirror, m))):
        print(f"  The mirror's own {p} is part of it; it is not from the tag.")


# ---- before and after deploying

def check(out: Path, mirrors: dict, relay: str, write: Path | None) -> None:
    """Both statements are signed, point at what the mirrors' main branch holds right now (byte for byte), and are not
    older than what the relay serves. Only then are the versions written for copies too old to read statements."""
    versions = {}
    with tempfile.TemporaryDirectory(prefix="pip-check-") as tmp:
        for half, url in mirrors.items():
            path = out / f"{half}.json"
            if not path.exists():
                fail(f"no signed statement for {half}: run sign.py release first")
            blob = path.read_bytes()
            try:
                st = json.loads(base64.b64decode(json.loads(blob)["statement"]))
            except (ValueError, KeyError):
                fail(f"{path} is not a statement")
            head = git("ls-remote", url, "refs/heads/main").split()
            if not head or head[0] != st.get("commit"):
                fail(f"{url} main is at {head[0][:12] if head else 'nothing'}, but {half} is signed for {str(st.get('commit'))[:12]}: push the mirror, or sign what is there")
            repo = signed.fetch(url, st["commit"], Path(tmp))
            try:
                st = signed.read(blob, half, keys=keys_at(repo, st["commit"], half))
            except signed.Refused as e:
                fail(f"{half}: {e}")
            if signed.digest_git(repo, st["commit"]) != st["files"] or installed(repo, st["commit"], half) != st["installed"]:
                fail(f"{half}: what {url} holds is not what was signed")
            if version_at(repo, st["commit"], half) != st["version"]:
                fail(f"{half}: the version at the commit is not the signed one")
            live = signed.get(relay.rstrip("/") + signed.PATH[half])
            if live:
                try:
                    old = signed.read(live, half, keys=keys_at(repo, st["commit"], half))
                    if old["sequence"] > st["sequence"] or newer(old["version"], st["version"]):
                        fail(f"{half}: the relay already serves a newer statement ({old['version']}, number {old['sequence']}); this checkout is behind")
                except signed.Refused:
                    pass  # the first signed release, or a key just replaced
            versions[half] = st["version"]
            print(f"{half}: {st['version']} at {st['commit'][:12]}, number {st['sequence']}, matches {url}")
    if write:
        write.write_text(json.dumps({"hermes": versions["hermes"], "codex": versions["codex"]}) + "\n", encoding="utf-8")
        print(f"wrote {write.relative_to(ROOT) if write.is_relative_to(ROOT) else write}")


def served(out: Path, relay: str) -> None:
    for name in ("halves.json", *(p.lstrip("/") for p in signed.PATH.values())):
        local = (out.parent / name).read_bytes()
        try:
            with urllib.request.urlopen(urllib.request.Request(f"{relay.rstrip('/')}/{name}?{os.getpid()}", headers={"cache-control": "no-cache", "user-agent": "pip-signed/1"}), timeout=20) as r:
                there = r.read()
        except OSError:
            fail(f"the relay does not serve {name} yet")
        if there != local:
            fail(f"the relay serves another {name} than this checkout")
    print("the relay serves both signed statements and halves.json")


def main() -> None:
    global KEY
    a = argparse.ArgumentParser(prog="sign.py", description=__doc__.split("\n\n")[0])
    a.add_argument("what", choices=["key", "public", "release", "check", "served"])
    a.add_argument("tag", nargs="?"); a.add_argument("half", nargs="?", choices=["hermes", "codex"])
    a.add_argument("--key", type=Path, default=KEY); a.add_argument("--passphrase", action="store_true")
    a.add_argument("--public", type=Path, help="release: the public repository, with the tag")
    a.add_argument("--mirror", type=Path, help="release: the mirror clone tools/mirror.sh just committed in")
    a.add_argument("--out", type=Path, default=OUT); a.add_argument("--relay", default=RELAY)
    a.add_argument("--hermes", default=MIRRORS["hermes"]); a.add_argument("--codex", default=MIRRORS["codex"])
    a.add_argument("--write", type=Path, help="check: write the versions here (halves.json)")
    o = a.parse_args(); KEY = o.key
    if o.what == "key":
        make_key(KEY, o.passphrase)
    elif o.what == "public":
        show(load_key(KEY))
    elif o.what == "release":
        if not (o.tag and o.half and o.public and o.mirror):
            fail("release needs TAG, hermes or codex, --public and --mirror")
        release(o.tag, o.half, o.public.expanduser(), o.mirror.expanduser(), o.out)
    elif o.what == "check":
        check(o.out, {"hermes": o.hermes, "codex": o.codex}, o.relay, o.write)
    else:
        served(o.out, o.relay)


if __name__ == "__main__":
    main()
