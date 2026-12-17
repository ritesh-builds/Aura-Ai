"""My Todo pre-tool policy. Only inspects requests, never runs their contents."""
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import sys
import time


WORKSPACE_ROOT = Path(__file__).resolve().parents[1]
AGENTS_DIR = WORKSPACE_ROOT / ".agents"
AUDIT_LOG_FILE = AGENTS_DIR / "audit.log"
APPROVED_LOCK_FILE = AGENTS_DIR / "APPROVED"
ALLOW_NET_FILE = AGENTS_DIR / "ALLOW_NET"
ALLOW_INSTALL_FILE = AGENTS_DIR / "ALLOW_INSTALL"
MAX_INPUT = 1_048_576
GIT = re.compile(r"(?<![\w-])git(?:\.exe|\.cmd|\.bat)?(?![\w-])", re.I)
DESTRUCTIVE = re.compile(r"\b(?:drop|truncate|delete|destroy)\b", re.I)
SENSITIVE = re.compile(r"^\.env|credentials|^id_(?:rsa|dsa|ed25519|ecdsa)|^secrets?\.", re.I)


def policy():
    source = AGENTS_DIR / "hooks.json"
    if AGENTS_DIR.is_symlink() or AGENTS_DIR.is_junction() or not regular(source):
        raise ValueError
    config = json.loads(source.read_text(encoding="utf-8"))
    if (config["version"] != 3 or type(config["approval_seconds"]) is not int
            or not 0 < config["approval_seconds"] <= 300):
        raise ValueError
    for key in ("protected_names", "sensitive_names", "sensitive_extensions"):
        values = config[key]
        if not isinstance(values, list) or not values or not all(
                isinstance(v, str) and v.strip() for v in values):
            raise ValueError
    if ".agents" not in config["protected_names"] or not {
            "APPROVED", "ALLOW_NET", "ALLOW_INSTALL", "audit.log"
    }.issubset(config["sensitive_names"]):
        raise ValueError
    return config


def regular(path):
    """Reject existing links and special files for audit and human consent."""
    return (path.parent == AGENTS_DIR and not path.is_symlink() and not path.is_junction() and path.is_file()
            and path.stat().st_nlink == 1 and path.resolve(strict=True).parent == AGENTS_DIR)


def inspect_file_access(file_path, action="read"):
    if action not in {"read", "write"} or not isinstance(file_path, str) or not file_path.strip():
        return False, "invalid_file_action"
    try:
        path = Path(file_path)
        if (file_path.startswith(("\\", "//")) or (path.drive and not path.is_absolute())
                or any(c in file_path for c in "\r\n\0*?[]") or ".." in path.parts):
            return False, "invalid_path"
        target = WORKSPACE_ROOT / path
        parts = target.relative_to(WORKSPACE_ROOT).parts
        config = policy()
        denied = {s.casefold() for s in config["sensitive_names"]}
        protected = {s.casefold() for s in config["protected_names"]}
        current = WORKSPACE_ROOT
        for part in parts:
            name = part.casefold()
            if (name in denied or SENSITIVE.search(name)
                    or name.endswith(tuple(config["sensitive_extensions"]))):
                return False, "sensitive_path"
            if action == "write" and name in protected:
                return False, "protected_policy"
            if ":" in part or part.endswith((" ", ".")) or "~" in part or os.path.isreserved(part):
                return False, "invalid_path"
            current /= part
            if current.is_symlink() or current.is_junction():
                return False, "linked_path"
        if not target.resolve().is_relative_to(WORKSPACE_ROOT):
            return False, "outside_project"
        if target.is_file() and target.stat().st_nlink != 1:
            return False, "linked_path"
        if action == "write" and (not parts or target.is_dir()):
            return False, "invalid_target"
        return True, "path_checked"
    except (OSError, ValueError, RuntimeError, TypeError, KeyError):
        return False, "path_check_failed"


def grant_valid(path, digest, now):
    try:
        if not regular(path) or path.stat().st_size > 256:
            return False
        value = path.read_text(encoding="utf-8-sig").strip()
        match = re.fullmatch(r"([0-9]{10}):([a-f0-9]{64})", value)
        return bool(match and match[2] == digest
                    and 0 <= now - int(match[1]) < policy()["approval_seconds"])
    except (OSError, ValueError, TypeError, KeyError):
        return False


def require_approval(kind, payload, *, network=False, install=False):
    """One short-lived grant per exact operation, shared only across identical retries."""
    data = json.dumps([str(WORKSPACE_ROOT), kind, payload], sort_keys=True, separators=(",", ":"))
    digest = hashlib.sha256(data.encode()).hexdigest()
    now = int(time.time())
    required = [APPROVED_LOCK_FILE]
    if network or install:
        required.append(ALLOW_NET_FILE)
    if install:
        required.append(ALLOW_INSTALL_FILE)
    missing = [p.name for p in required if not grant_valid(p, digest, now)]
    if missing:
        return False, "approval_required " + ",".join(missing) + f" {now}:{digest}"
    return True, "approved"


def inspect_git_command(command):
    return (False, "git_forbidden") if GIT.search(command) else (True, "no_git")


def inspect_database_query(query):
    # Detection only. This does not authorize a connection or any SQL execution.
    if DESTRUCTIVE.search(query):
        return False, "destructive_operation"
    return True, "no_destructive_keyword"


def inspect_command(command):
    """Accept a limited grammar. Unknown shells, redirection and chained commands fail closed."""
    if not isinstance(command, str) or not command.strip() or len(command) > 8192:
        return False, "invalid_command"
    if GIT.search(command):
        return False, "git_forbidden"
    if DESTRUCTIVE.search(command):
        return False, "destructive_operation"
    if re.search(r"[\x00-\x1f;&|<>$%(){}!\x60^@#]", command):
        return False, "complex_shell"
    try:
        words = shlex.split(command, posix=False)
    except ValueError:
        return False, "invalid_command"
    if not words:
        return False, "invalid_command"
    exe, args = words[0].casefold(), words[1:]
    if exe in {"get-content", "get-item", "get-childitem", "cat", "type", "ls", "dir"}:
        if args and args[0].casefold() == "-literalpath":
            args = args[1:]
        if not args and exe in {"get-childitem", "ls", "dir"}:
            args = ["."]
        if len(args) != 1 or args[0].startswith("-"):
            return False, "expected_one_path"
        path = args[0]
        if path[:1] in {"'", '"'} and path[-1:] == path[:1]:
            path = path[1:-1]
        if not path or path.startswith("-") or re.search(r"""["',]""", path):
            return False, "invalid_path"
        ok, reason = inspect_file_access(path)
        if not ok:
            return False, reason
    elif exe in {"curl", "curl.exe", "invoke-webrequest", "invoke-restmethod"}:
        if len(args) != 1 or not re.fullmatch(r"https://[A-Za-z0-9.-]+(?:/[\w./-]*)?", args[0]):
            return False, "expected_https_url"
        return require_approval("shell", command, network=True)
    elif exe in {"npm", "pnpm", "yarn", "pip", "pip3", "composer"} and args and args[0] in {
            "install", "i", "ci", "add", "require"}:
        if not all(re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]*", name) for name in args[1:]):
            return False, "invalid_package"
        return require_approval("shell", command, install=True)
    elif command.strip() in {"mvn test", "npm test", "npm run build", "npm run dev"}:
        # Build tools may resolve dependencies or invoke project scripts.
        return require_approval("shell", command, network=True)
    elif command.strip() not in {"Get-Location", "pwd", "python -B .agents/test_guard.py",
                                  "python -I -B .agents/test_guard.py"}:
        return False, "unsupported_command"
    return require_approval("shell", command)


def inspect_patch(patch):
    if not isinstance(patch, str):
        return False, "invalid_patch"
    lines = patch.splitlines()
    if len(lines) < 3 or lines[0] != "*** Begin Patch" or lines[-1] != "*** End Patch":
        return False, "invalid_patch"
    count = 0
    for line in lines[1:-1]:
        if line == "*** End of File":
            continue
        if not line.lstrip().startswith("***"):
            continue
        match = re.fullmatch(r"\*\*\* (?:Add|Update) File: (.+)", line)
        if not match or match[1] != match[1].strip():
            return False, "unsupported_patch_operation"
        ok, reason = inspect_file_access(match[1], "write")
        if not ok:
            return False, reason
        count += 1
    if count == 0:
        return False, "invalid_patch"
    return require_approval("patch", patch)


def inspect_event(event):
    tool = event.get("tool_name")
    data = event.get("tool_input")
    if not isinstance(data, dict) or not isinstance(tool, str):
        return False, "invalid_event"
    for cwd in (event.get("cwd"), data.get("working_directory"), data.get("cwd"), data.get("workdir")):
        if cwd is not None and (not isinstance(cwd, str) or Path(cwd).absolute() != WORKSPACE_ROOT):
            return False, "use_project_root"
    if tool in {"Bash", "Shell", "PowerShell", "exec_command"}:
        if (data.get("env") or data.get("shell") or data.get("run_in_background")
                or data.get("tty") or ("cmd" in data and "command" in data)):
            return False, "unsupported_shell_options"
        return inspect_command(data.get("cmd" if tool == "exec_command" else "command"))
    if tool == "apply_patch":
        return inspect_patch(data.get("command"))
    if tool in {"Read", "Write", "Edit", "MultiEdit", "ReadFile", "WriteFile"}:
        paths = [data[k] for k in ("file_path", "path", "target_file") if k in data]
        if len(paths) != 1:
            return False, "expected_one_path"
        if tool in {"Read", "ReadFile"}:
            return inspect_file_access(paths[0])
        ok, reason = inspect_file_access(paths[0], "write")
        if not ok:
            return False, reason
        return require_approval(tool, data)
    return False, "unsupported_tool"


def audit(allowed, reason):
    # Only fixed decision codes reach disk. No command, body, path, digest or exception text.
    if AGENTS_DIR.is_symlink() or AGENTS_DIR.is_junction():
        raise ValueError
    if os.path.lexists(AUDIT_LOG_FILE) and not regular(AUDIT_LOG_FILE):
        raise ValueError
    entry = {"utc": int(time.time()), "allowed": allowed, "code": reason.split()[0]}
    with AUDIT_LOG_FILE.open("a", encoding="utf-8") as log:
        log.write(json.dumps(entry) + "\n")


def decide(event):
    try:
        policy()
        allowed, reason = inspect_event(event)
    except Exception:
        allowed, reason = False, "invalid_event"
    try:
        audit(allowed, reason)
    except Exception:
        return False, "audit_unavailable"
    return allowed, reason


def response(host, allowed, reason):
    if host == "cursor":
        if allowed:
            return {"permission": "allow"}
        return {"permission": "deny", "user_message": reason, "agent_message": reason}
    if allowed:
        return {}
    return {"hookSpecificOutput": {"hookEventName": "PreToolUse",
            "permissionDecision": "deny", "permissionDecisionReason": reason}}


def windsurf_event(event):
    name = event["agent_action_name"]
    info = event["tool_info"]
    if name == "pre_run_command":
        return {"tool_name": "Shell", "tool_input": {
            "command": info["command_line"], "cwd": info.get("cwd", info.get("working_directory"))}}
    tool = {"pre_read_code": "Read", "pre_write_code": "Write"}[name]
    return {"tool_name": tool, "tool_input": info}


def main(args):
    if len(args) == 2 and args[0] == "--hook" and args[1] in {"cursor", "codex", "claude", "windsurf"}:
        try:
            raw = sys.stdin.buffer.read(MAX_INPUT + 1)
            event = json.loads(raw) if len(raw) <= MAX_INPUT else None
        except Exception:
            event = None
        if args[1] == "windsurf":
            try:
                event = windsurf_event(event)
            except Exception:
                event = None
            allowed, reason = decide(event)
            if not allowed:
                print(reason, file=sys.stderr)
            return 0 if allowed else 2
        allowed, reason = decide(event)
        print(json.dumps(response(args[1], allowed, reason)))
        return 0
    if len(args) == 1:
        allowed, reason = decide({"tool_name": "Shell", "tool_input": {"command": args[0]}})
        print(reason)
        return 0 if allowed else 1
    print("Expected a single command for inspection or --hook HOST", file=sys.stderr)
    return 2


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
