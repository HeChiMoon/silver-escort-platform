# Docs: https://github.com/HeChiMoon/chronic-care-fhir-platform/wiki/Code-Notes#verify-gates
import argparse
import ast
import io
import json
import os
import re
import sys
import tokenize
from pathlib import Path
from urllib.parse import unquote, urlparse

URL_RE = re.compile(r"(?:https?://|file:///)[^\s\"'<>]+", re.IGNORECASE)
CODING_RE = re.compile(r"^#.*coding[:=]\s*[-\w.]+", re.IGNORECASE)
SECRET_PATTERNS = [
    re.compile(r"\bsk-[A-Za-z0-9_\-]{16,}\b", re.ASCII),
    re.compile(r"\bghp_[A-Za-z0-9]{20,}\b", re.ASCII),
    re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}\b", re.ASCII),
    re.compile(r"\bAKIA[0-9A-Z]{16}\b", re.ASCII),
    re.compile(r"\bxox[bp]-[A-Za-z0-9\-]{10,}\b", re.ASCII),
    re.compile(r"\bBearer\s+[A-Za-z0-9_\-\.=+/]{24,}", re.IGNORECASE | re.ASCII),
]
LOCAL_PATH_PATTERNS = [
    re.compile(r"(?<![A-Za-z0-9_:])/(?:Users|home)/([^\s\"'`<>|;,)\]]+)", re.ASCII),
    re.compile(r"\b[A-Za-z]:(?:\\+|/)Users(?:\\+|/)([^\s\"'`<>|;,)\]]+)", re.ASCII),
]
KEBAB_CASE_RE = re.compile(r"^[a-z0-9]+(?:-[a-z0-9]+)*$", re.ASCII)
MD_LINK_RE = re.compile(r"!?\[[^\]]*\]\(([^)]+)\)")
INLINE_CODE_RE = re.compile(r"`[^`]*`")
EXTERNAL_SIDE_EFFECT_RE = re.compile(
    r"(?:^|[;&|]\s*)(?:git\s+push\b|gh\s+pr\s+create\b|npm\s+publish\b|vercel\s+--prod\b|wrangler\s+deploy\b|serverless\s+deploy\b|firebase\s+deploy\b)",
    re.IGNORECASE,
)
SKIP_DIRS = {".git", "node_modules", "__pycache__", "dist", "build", ".checkup-trash"}
TEXT_SCAN_EXTS = {".md", ".json", ".ps1", ".py", ".mdc", ".txt", ".js", ".mjs", ".ts", ".yml", ".yaml", ".toml"}
LARGE_SOURCE_EXTS = {".js", ".py", ".ps1", ".ts"}
LARGE_SOURCE_BYTES = 20480
PLACEHOLDER_USERS = {"...", "\u2026", "<username>", "<user>", "%userprofile%", "$user", "$env:username"}


def configure_stdio():
    for s in (sys.stdout, sys.stderr):
        if hasattr(s, "reconfigure"):
            try:
                s.reconfigure(errors="backslashreplace")
            except Exception:
                pass


def find_agents_config(workspace: Path):
    for rel in ("multi-agent/config/agents.json", "04-\u591a\u667a\u80fd\u4f53/config/agents.json"):
        p = workspace / rel
        if p.is_file():
            return p
    return None


def load_json_safe(path: Path):
    try:
        return json.loads(path.read_text(encoding="utf-8-sig")), None
    except Exception as exc:
        return None, str(exc)


def normalize_path(path_str: str, base: Path) -> Path:
    p = Path(path_str)
    return Path(os.path.normcase(os.path.abspath(str(p if p.is_absolute() else base / p))))


def is_under(target: Path, directory: Path) -> bool:
    t, d = str(target).rstrip("\\/"), str(directory).rstrip("\\/")
    return t == d or t.startswith(d + os.sep)


def has_skipped_dir(path: Path, root: Path) -> bool:
    try:
        parts = path.relative_to(root).parts[:-1]
    except ValueError:
        parts = path.parts[:-1]
    return any(part in SKIP_DIRS for part in parts)


def check_file_url_exists(url: str):
    if not url.lower().startswith("file:///"):
        return True, None
    parsed = urlparse(url)
    raw = unquote(parsed.path or "")
    if re.match(r"^/[A-Za-z]:/", raw):
        raw = raw[1:]
    target, anchor = Path(raw), parsed.fragment or ""
    if not target.exists():
        return False, f"missing file target: {url}"
    if anchor and target.is_file():
        text = target.read_text(encoding="utf-8-sig", errors="replace")
        pat = re.compile(r"(?im)^#{1,6}\s+.*?" + re.escape(anchor) + r"\s*$")
        if not pat.search(text) and f'id="{anchor}"' not in text:
            return False, f"missing anchor #{anchor} in {target}"
    return True, None


def scan_python_file(path: Path):
    issues = []
    text = path.read_text(encoding="utf-8-sig")
    try:
        tree = ast.parse(text, filename=str(path))
    except SyntaxError as exc:
        return [f"python syntax error at line {exc.lineno}: {exc.msg}"]
    for node in ast.walk(tree):
        if isinstance(node, (ast.Module, ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef)):
            if node.body and isinstance(node.body[0], ast.Expr):
                val = node.body[0].value
                if isinstance(val, ast.Constant) and isinstance(val.value, str):
                    issues.append(f"python docstring disallowed at line {node.body[0].lineno}")
    try:
        for tok in tokenize.generate_tokens(io.StringIO(text).readline):
            if tok.type != tokenize.COMMENT:
                continue
            lineno, comment = tok.start[0], tok.string.strip()
            if (lineno == 1 and comment.startswith("#!")) or (lineno <= 2 and CODING_RE.match(comment)):
                continue
            if not URL_RE.search(comment):
                issues.append(f"non-URL python comment at line {lineno}")
            else:
                for m in URL_RE.finditer(comment):
                    ok, err = check_file_url_exists(m.group(0))
                    if not ok:
                        issues.append(f"broken URL at line {lineno}: {err}")
    except tokenize.TokenError as exc:
        issues.append(f"python tokenize error: {exc}")
    return issues


def scan_ps1_or_js_file(path: Path):
    issues = []
    is_ps1 = path.suffix.lower() == ".ps1"
    b_open, b_close, l_mark, label = ("<#", "#>", "#", "ps1") if is_ps1 else ("/*", "*/", "//", "js")
    in_block, start_line, buf = False, 0, []
    for idx, raw in enumerate(path.read_text(encoding="utf-8-sig").splitlines(), 1):
        s = raw.strip()
        if in_block:
            buf.append(s)
            if b_close in s:
                if not URL_RE.search("\n".join(buf)):
                    issues.append(f"non-URL {label} block comment at line {start_line}")
                in_block, buf = False, []
            continue
        if s.startswith(b_open):
            if b_close in s[2:]:
                if not URL_RE.search(s):
                    issues.append(f"non-URL {label} block comment at line {idx}")
            else:
                in_block, start_line, buf = True, idx, [s]
            continue
        if s.startswith(l_mark):
            if not URL_RE.search(s):
                issues.append(f"non-URL {label} comment at line {idx}")
            else:
                for m in URL_RE.finditer(s):
                    ok, err = check_file_url_exists(m.group(0))
                    if not ok:
                        issues.append(f"broken URL at line {idx}: {err}")
    return issues


def scan_secrets_in_dir(base_dir: Path, seen=None):
    hits = []
    if not base_dir.exists():
        return hits
    root = base_dir if base_dir.is_dir() else base_dir.parent
    for p in ([base_dir] if base_dir.is_file() else base_dir.rglob("*")):
        if not p.is_file() or has_skipped_dir(p, root) or p.suffix.lower() not in TEXT_SCAN_EXTS:
            continue
        norm = os.path.normcase(os.path.abspath(str(p)))
        if seen is not None:
            if norm in seen:
                continue
            seen.add(norm)
        text = p.read_text(encoding="utf-8-sig", errors="replace")
        for pat in SECRET_PATTERNS:
            for m in pat.finditer(text):
                tok = m.group(0)
                if "REDACTED" not in tok and "xxxx" not in tok.lower():
                    hits.append(f"possible secret in {p}: {tok[:10]}...")
    return hits


def scan_local_paths_in_target(target: Path, ext_docs_norm: str, seen=None):
    findings, warnings = [], []
    if not target.exists():
        return findings, warnings
    root = target if target.is_dir() else target.parent
    for p in ([target] if target.is_file() else target.rglob("*")):
        if not p.is_file() or has_skipped_dir(p, root) or p.name.lower() == "verify-gates.py" or p.suffix.lower() not in TEXT_SCAN_EXTS:
            continue
        norm = os.path.normcase(os.path.abspath(str(p)))
        if seen is not None:
            if norm in seen:
                continue
            seen.add(norm)
        for lineno, line in enumerate(p.read_text(encoding="utf-8-sig", errors="replace").splitlines(), 1):
            for pat in LOCAL_PATH_PATTERNS:
                for m in pat.finditer(line):
                    raw, tail = m.group(0), m.group(1)
                    if "<USERNAME>" in raw or "%USERPROFILE%" in raw:
                        continue
                    seg = re.split(r"[\\/]", tail, maxsplit=1)[0].strip()
                    if not seg or seg.lower() in PLACEHOLDER_USERS or seg[0] in "<%$":
                        continue
                    cand = re.sub(r"\\+", "/", raw).lower().rstrip("/")
                    if ext_docs_norm and (cand == ext_docs_norm or cand.startswith(ext_docs_norm + "/")):
                        warnings.append(f"{p}:{lineno}: local external_docs_dir under user home; prefer HTTPS Wiki")
                        continue
                    findings.append(f"local user path in {p}:{lineno}: {raw[:60]}")
    return findings, warnings


def parse_skill_frontmatter(lines):
    if not lines or lines[0].strip() != "---":
        return None, 0
    end_idx = next((i for i in range(1, len(lines)) if lines[i].strip() == "---"), None)
    if end_idx is None:
        return None, 0
    meta, cur = {}, None
    for raw in lines[1:end_idx]:
        if not raw.strip():
            continue
        if cur is not None and raw[0] in (" ", "\t"):
            meta[cur].append(raw.strip())
            continue
        m = re.match(r"^([A-Za-z0-9_-]+)\s*:\s*(.*)$", raw)
        if not m:
            cur = None
            continue
        key, val = m.group(1).strip(), m.group(2).strip()
        if val in (">", ">-", "|", "|-"):
            meta[key], cur = [], key
        else:
            if len(val) >= 2 and val[0] == val[-1] and val[0] in ('"', "'"):
                val = val[1:-1]
            meta[key], cur = ([val] if val else []), key
    return {k: " ".join(v).strip() for k, v in meta.items()}, end_idx + 1


def check_skill_md(skill_md: Path):
    issues = []
    lines = skill_md.read_text(encoding="utf-8-sig", errors="replace").splitlines()
    if len(lines) > 500:
        issues.append(f"{skill_md}: exceeds 500 lines ({len(lines)})")
    meta, body_start = parse_skill_frontmatter(lines)
    if meta is None:
        issues.append(f"{skill_md}: missing or unclosed YAML frontmatter")
    else:
        name, desc, dir_name = meta.get("name", ""), meta.get("description", ""), skill_md.parent.name
        if not name:
            issues.append(f"{skill_md}: frontmatter missing 'name'")
        else:
            if not KEBAB_CASE_RE.match(name):
                issues.append(f"{skill_md}: frontmatter 'name' ({name}) must be kebab-case")
            if name != dir_name:
                issues.append(f"{skill_md}: frontmatter 'name' ({name}) does not match directory '{dir_name}'")
        if not desc:
            issues.append(f"{skill_md}: frontmatter missing non-empty 'description'")

    in_fence = False
    for offset, raw in enumerate(lines[body_start:], body_start + 1):
        s = raw.strip()
        if s.startswith("```") or s.startswith("~~~"):
            in_fence = not in_fence
            continue
        if in_fence:
            continue
        for m in MD_LINK_RE.finditer(INLINE_CODE_RE.sub("", raw)):
            target = m.group(1).strip()
            if target.startswith("<") and target.endswith(">"):
                target = target[1:-1].strip()
            target = target.split()[0] if target.split() else ""
            if not target or target.lower().startswith(("http://", "https://", "file:///", "mailto:", "#")):
                continue
            if any(ch in target for ch in ("{{", "}}", "<", ">", "$", "%")):
                continue
            rel_part = unquote(target.split("#", 1)[0].split("?", 1)[0]).strip()
            if rel_part and not (skill_md.parent / rel_part).exists():
                issues.append(f"{skill_md}:{offset}: broken relative link '{target}'")
    return issues


def run_cli_checks(workspace: Path, extra_paths=None):
    findings, warnings, checked_scripts = [], [], 0
    cfg_path = find_agents_config(workspace)
    multi_agent_root, allowlist, ext_docs_norm = None, set(), ""

    if cfg_path is not None:
        multi_agent_root = cfg_path.parent.parent
        cfg, err = load_json_safe(cfg_path)
        if err:
            findings.append(f"invalid agents.json ({cfg_path}): {err}")
        else:
            ext_dir = cfg.get("external_docs_dir")
            if isinstance(ext_dir, str) and ext_dir.strip():
                ext_docs_norm = re.sub(r"\\+", "/", os.path.abspath(ext_dir.strip())).lower().rstrip("/")
            allowlist = {str(normalize_path(r.strip(), workspace)) for r in cfg.get("large_file_allowlist", []) if isinstance(r, str) and r.strip()}
            for key in ("external_docs_url", "code_notes_url"):
                u = cfg.get(key)
                if isinstance(u, str) and u.strip():
                    ok, uerr = check_file_url_exists(u.strip())
                    if not ok:
                        findings.append(f"agents.json {key}: {uerr}")
            for agent in cfg.get("agents", []):
                for field in ("wrapper_script", "subagent_file"):
                    rel = agent.get(field)
                    if rel and not (workspace / rel).is_file():
                        findings.append(f"agents.json missing {field}: {rel}")
                u = agent.get("external_doc_url")
                if isinstance(u, str) and u.strip():
                    ok, uerr = check_file_url_exists(u.strip())
                    if not ok:
                        findings.append(f"agents.json agent url: {uerr}")
        if (multi_agent_root / "records" / "README.md").exists():
            findings.append(f"disallowed file exists: {multi_agent_root / 'records' / 'README.md'}")

    hooks_path = workspace / ".agents" / "hooks.json"
    if hooks_path.is_file():
        hooks_data, herr = load_json_safe(hooks_path)
        if herr:
            findings.append(f"invalid hooks.json: {herr}")
        elif not isinstance(hooks_data, dict):
            findings.append("hooks.json root must be a JSON object")
        elif "hooks" in hooks_data and len(hooks_data) == 1:
            findings.append("hooks.json uses invalid wrapper key 'hooks'")

    skill_files = sorted((workspace / ".agents" / "skills").glob("*/SKILL.md")) if (workspace / ".agents" / "skills").is_dir() else []
    if (workspace / "SKILL.md").is_file():
        skill_files.append(workspace / "SKILL.md")
    for smd in skill_files:
        findings.extend(check_skill_md(smd))

    scan_roots = [workspace / ".agents" / "scripts"] + [normalize_path(ep.strip(), workspace) for ep in (extra_paths or []) if ep.strip()]
    seen = set()
    for root in scan_roots:
        base_root = root if root.is_dir() else root.parent
        for f in ([root] if root.is_file() else (list(root.rglob("*")) if root.is_dir() else [])):
            if not f.is_file() or has_skipped_dir(f, base_root):
                continue
            norm = os.path.normcase(os.path.abspath(str(f)))
            if norm in seen:
                continue
            seen.add(norm)
            ext = f.suffix.lower()
            if ext == ".py":
                checked_scripts += 1
                findings.extend(f"{f}: {i}" for i in scan_python_file(f))
            elif ext in {".ps1", ".js", ".mjs", ".ts"}:
                checked_scripts += 1
                findings.extend(f"{f}: {i}" for i in scan_ps1_or_js_file(f))
            if ext in LARGE_SOURCE_EXTS and norm not in allowlist:
                size = f.stat().st_size
                if size > LARGE_SOURCE_BYTES:
                    warnings.append(f"{f}: exceeds {LARGE_SOURCE_BYTES}B ({size}B, ~{size // 4} tokens)")

    secret_seen = set()
    agents_dir = workspace / ".agents"
    has_structured = agents_dir.is_dir() or multi_agent_root is not None
    if agents_dir.is_dir():
        findings.extend(scan_secrets_in_dir(agents_dir, secret_seen))
    if multi_agent_root is not None:
        findings.extend(scan_secrets_in_dir(multi_agent_root, secret_seen))
    for ep in (extra_paths or []):
        if ep.strip():
            findings.extend(scan_secrets_in_dir(normalize_path(ep.strip(), workspace), secret_seen))
    if not has_structured:
        findings.extend(scan_secrets_in_dir(workspace, secret_seen))

    lp_seen = set()
    lp_targets = [agents_dir]
    if multi_agent_root is not None:
        lp_targets.append(multi_agent_root / "config")
    if (workspace / "AGENTS.md").is_file():
        lp_targets.append(workspace / "AGENTS.md")
    for lt in lp_targets:
        lpf, lpw = scan_local_paths_in_target(lt, ext_docs_norm, lp_seen)
        findings.extend(lpf)
        warnings.extend(lpw)

    return {
        "ok": len(findings) == 0,
        "workspace": str(workspace),
        "checked_scripts": checked_scripts,
        "findings": findings,
        "warnings": warnings,
    }


def resolve_workspace_from_hook(payload: dict) -> Path:
    ws_list = payload.get("workspacePaths") or []
    if ws_list:
        return Path(ws_list[0])
    if payload.get("cwd"):
        return Path(payload["cwd"])
    return Path(__file__).resolve().parents[2]


def handle_pre_tool(payload: dict) -> dict:
    workspace = resolve_workspace_from_hook(payload)
    tc = payload.get("toolCall") or {}
    name, args = (tc.get("name") or "").lower(), tc.get("args") or {}
    cfg_path = find_agents_config(workspace)
    protected, rec_readme = [], None
    if cfg_path is not None:
        rec_readme = normalize_path(str(cfg_path.parent.parent / "records" / "README.md"), workspace)
        cfg, _ = load_json_safe(cfg_path)
        if isinstance(cfg, dict):
            protected = [normalize_path(r.strip(), workspace) for r in cfg.get("protected_dirs", []) if isinstance(r, str) and r.strip()]

    if name in {"write_file", "edit_file"}:
        target_str = args.get("Path") or args.get("path") or ""
        if target_str:
            target = normalize_path(target_str, workspace)
            if rec_readme is not None and target == rec_readme:
                return {"decision": "deny", "reason": "Blocked: do not create records/README.md."}
            for pdir in protected:
                if is_under(target, pdir):
                    return {"decision": "deny", "reason": f"Blocked: {target_str} is inside protected read-only path."}

    if name == "run_command":
        cmd = args.get("CommandLine") or args.get("commandLine") or ""
        if EXTERNAL_SIDE_EFFECT_RE.search(cmd):
            return {"decision": "ask", "reason": "External side-effect (push/deploy/publish). Preview and confirm first."}
    return {"decision": "allow"}


def handle_stop(payload: dict) -> dict:
    if payload.get("continuationActive"):
        return {"decision": "allow"}
    reason = payload.get("terminationReason") or ""
    if reason and reason != "NO_TOOL_CALL":
        return {"decision": "allow"}
    res = run_cli_checks(resolve_workspace_from_hook(payload))
    if not res["ok"]:
        return {"decision": "continue", "reason": f"Gate failed ({len(res['findings'])}): {'; '.join(res['findings'][:5])}"}
    return {"decision": "allow"}


def main():
    configure_stdio()
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", choices=("cli", "pre-tool", "stop"), default="cli")
    parser.add_argument("--workspace", default="")
    parser.add_argument("--check-paths", default="")
    args = parser.parse_args()

    if args.mode == "cli":
        ws = Path(args.workspace).resolve() if args.workspace else Path(__file__).resolve().parents[2]
        extras = [p for p in args.check_paths.split(",") if p.strip()] if args.check_paths else []
        res = run_cli_checks(ws, extras)
        sys.stdout.write(json.dumps(res, ensure_ascii=False, indent=2) + "\n")
        sys.exit(0 if res["ok"] else 1)

    raw = sys.stdin.read().lstrip("\ufeff")
    try:
        payload = json.loads(raw) if raw.strip() else {}
    except Exception:
        payload = {}
    out = handle_pre_tool(payload) if args.mode == "pre-tool" else handle_stop(payload)
    sys.stdout.write(json.dumps(out, ensure_ascii=False) + "\n")
    sys.exit(0)


if __name__ == "__main__":
    main()
