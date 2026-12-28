#!/usr/bin/env python3
"""Local-only discovery, change planning and candidate checks. Python 3.9+.

discover reports paths and candidate line numbers without sending any text.
plan emits source text, so only run on a reviewed resource file.
generate merges reviewed JSON translations into a new candidate. Pass a JSON
object with locale, sourceDigest, targetDigest from plan and entries mapping each
task key to its reviewed translation. Use {} as the initial target if needed.
check validates a separately drafted candidate. --out only creates a new file.
"""
import argparse
from collections import Counter
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import sys
from xml.etree import ElementTree as ET

LIMIT = 2 * 1024 * 1024
SKIP = {'build', 'out', 'target', 'node_modules', 'vendor', 'dist', '__pycache__',
        'Pods', 'DerivedData', 'venv', 'generated', 'coverage'}
INLINE = re.compile(
    r'''(?:\b(?:t|tr|SkillTitle|SkillNote|Text|TextView|setText|setTitle|setMessage|Button|Label|title|alert|'''
    r'''placeholder|contentDescription|aria-label|label|hint|message|toast|description)'''
    r'''\s*[(=:]\s*["'`][^"'\n`]+|>[^<>{}\n]*[^\s<>{}\d][^<>\n]*<)''')
FORMAT = re.compile(
    r"%%|%n|%(?:(\d+)\$)?([-#+ 0,(<]*)(?:\d+)?(?:\.\d+)?([tT][a-zA-Z]|[bBhHsScCdoxXeEfgGaA])"
    r"|\$\{[\w.]+\}|\{\{\s*[\w.]+\s*\}\}|\{[\w.]+(?::[^{}]*)?\}|\{\}"
    r"|%\([\w.]+\)[a-zA-Z]|%@|%\d+\$@|\\[nrt]")
CATEGORIES = {'zero', 'one', 'two', 'few', 'many', 'other'}


def read(path):
    if path.is_symlink() or not path.is_file():
        raise ValueError(f'Expected a regular file: {path}')
    with path.open('rb') as f:
        data = f.read(LIMIT + 1)
    if len(data) > LIMIT:
        raise ValueError(f'File exceeds {LIMIT} bytes: {path}')
    return data


def mapping(text):
    def unique(pairs):
        result = {}
        for k, v in pairs:
            if k in result:
                raise ValueError(f'Duplicate key {k}')
            result[k] = v
        return result
    obj = json.loads(text, object_pairs_hook=unique)
    if not isinstance(obj, dict):
        raise ValueError('Expected a JSON object')
    return obj


def pointer(parent, name):
    return parent + '/' + name.replace('~', '~0').replace('/', '~1')


def entries(path, raw, candidate=False):
    text = raw.decode('utf-8-sig')
    values = {}
    if path.suffix == '.json':
        def flatten(node, key):
            if isinstance(node, dict) and node:
                for name, val in node.items():
                    flatten(val, pointer(key, name))
            elif isinstance(node, str):
                values[key] = (node, ())
            else:
                raise ValueError(f'Expected a string or nonempty object at {key}')
        if path.name == 'skill.json':
            raise ValueError('Treat skill.json as metadata, not a string table')
        data = mapping(text)
        if data or not candidate:
            flatten(data, '')
    elif path.suffix == '.xml':
        if re.search(r'<!DOCTYPE|<!ENTITY', text, re.I):
            raise ValueError('XML declarations of types and entities are unsupported')
        root = ET.fromstring(text)
        if root.tag != 'resources':
            raise ValueError('Expected Android resources')
        seen = set()
        for item in root:
            if item.tag not in ('string', 'plurals', 'string-array'):
                raise ValueError(f'Expected a text-only resource file, found {item.tag}')
            name = item.attrib['name']
            prefix = item.tag + '/' + name
            if not name or '/' in name or prefix in seen:
                raise ValueError(f'Duplicate or invalid resource {prefix}')
            seen.add(prefix)
            if item.get('translatable') == 'false':
                if candidate:
                    raise ValueError(f'Exclude non-translatable {prefix} from locale overlays')
                continue
            def add(key, el):
                if key in values:
                    raise ValueError(f'Duplicate {key}')
                tags = tuple(sorted((child.tag, tuple(sorted(child.attrib.items())))
                                    for child in el.iter() if child is not el))
                values[key] = (''.join(el.itertext()), (item.get('formatted', 'true'), tags))
            if item.tag == 'string':
                add(prefix, item)
            else:
                if not len(item):
                    raise ValueError(f'Empty group {prefix}')
                for index, child in enumerate(item):
                    if child.tag != 'item':
                        raise ValueError(f'Expected item in {prefix}')
                    suffix = child.attrib['quantity'] if item.tag == 'plurals' else str(index)
                    if item.tag == 'plurals' and suffix not in CATEGORIES:
                        raise ValueError(f'Invalid plural quantity {suffix}')
                    add(prefix + '/' + suffix, child)
                if item.tag == 'plurals' and prefix + '/other' not in values:
                    raise ValueError(f'Missing {prefix}/other')
        if not values:
            raise ValueError('No translatable resources')
    else:
        raise ValueError('Expected Android XML or JSON')
    return values


def discover(root):
    if root.is_symlink() or not root.is_dir():
        raise ValueError('Expected a project directory')
    files, skipped = [], []
    def onerror(err):
        skipped.append(str(err.filename))
    for base, dirs, names in os.walk(root, onerror=onerror):
        dirs[:] = sorted(d for d in dirs if not d.startswith('.')
                        and (d not in SKIP or (Path(base).name == 'skills' and d == 'build'))
                        and not (Path(base) / d).is_symlink())
        for name in sorted(names):
            p = Path(base) / name
            ext = p.suffix.lower()
            if name.startswith('.') or ext not in ('.json', '.xml', '.kt', '.java', '.js',
                    '.jsx', '.ts', '.tsx', '.swift', '.dart', '.html', '.vue', '.py',
                    '.po', '.arb', '.strings', '.xcstrings', '.xlf', '.properties'):
                continue
            if name in ('gradle.properties', 'local.properties') or p.is_symlink():
                continue
            row = {'path': str(p.relative_to(root))}
            try:
                text = read(p).decode('utf-8-sig')
                if name == 'skill.json':
                    obj = mapping(text)
                    row.update(kind='skill', fields=sorted(k for k in obj
                               if re.fullmatch(r'(?:name|description|agentGuide)(?:[A-Z]\w*)?', k)))
                elif ext == '.json':
                    if name.endswith('lock.json'):
                        continue
                    obj = mapping(text)
                    docs = obj.get('entries')
                    if (isinstance(obj.get('description'), str) and isinstance(docs, list) and docs
                            and all(isinstance(e, dict) and set(e) == {'title', 'text'} and
                                    all(isinstance(v, str) for v in e.values()) for e in docs)):
                        row.update(kind='skill-resource', count=len(docs))
                    else:
                        entries(p, text.encode())
                        row.update(kind='json-candidate')
                elif ext == '.xml' and re.search(r'<resources\b', text):
                    if not re.search(r'<(?:string|plurals|string-array)\b', text):
                        continue
                    if re.search(r'<!DOCTYPE|<!ENTITY', text, re.I):
                        raise ValueError('Unsafe XML declaration')
                    root_node = ET.fromstring(text)
                    resources = [el for el in root_node if el.tag in ('string','plurals','string-array')]
                    protected = sum(el.get('translatable') == 'false' for el in resources)
                    row.update(kind='android', qualifier=p.parent.name,
                               eligible=len(resources) - protected, protected=protected,
                               mixed=len(resources) != len(root_node))
                elif ext in ('.po', '.arb', '.strings', '.xcstrings', '.xlf', '.properties'):
                    row.update(kind='manual')
                else:
                    lines = [n for n, line in enumerate(text.splitlines(), 1) if INLINE.search(line)]
                    if not lines:
                        continue
                    row.update(kind='inline-candidate', lines=lines[:100], total=len(lines))
                files.append(row)
            except (OSError, ValueError, RecursionError, ET.ParseError):
                skipped.append(row['path'])
    return {'files': files, 'unclassified': skipped}


def tokens(text):
    result = []
    implicit = last = 0
    for token in FORMAT.finditer(text):
        pos, flags, kind = token.groups()
        if not kind:
            result.append(token[0])
            continue
        if '<' in flags:
            pos = last
        elif not pos:
            implicit += 1
            pos = implicit
        last = int(pos)
        spec = re.sub(r'^%(?:[0-9]+\$)?', '', token[0]).replace('<', '')
        result.append(f'{last}:{spec}')
    return Counter(result)


def plural_other(key):
    return key.rsplit('/', 1)[0] + '/other' if key.startswith('plurals/') else key


def generate(a, raw, result, tasks, target):
    """A delta authorizes exactly this planned set, against both input revisions."""
    if a.source.suffix != '.json' or a.reviewed.suffix != '.json':
        raise ValueError('Generation requires JSON string tables and a JSON delta')
    if result['extra']:
        raise ValueError('Target contains obsolete keys. Review removals separately')
    delta = mapping(read(a.reviewed).decode('utf-8-sig'))
    pins = {'locale', 'sourceDigest', 'targetDigest'}
    if set(delta) != pins | {'entries'} or any(delta[k] != result[k] for k in pins):
        raise ValueError('Locale or revision mismatch. Regenerate plan and review the delta')
    updates = delta['entries']
    keys = {task['key'] for task in tasks}
    if not isinstance(updates, dict) or set(updates) != keys:
        raise ValueError('Reviewed entries must match the planned JSON pointer keys exactly')
    if not keys or not all(isinstance(value, str) for value in updates.values()):
        raise ValueError('Expected at least one reviewed translation and only strings')

    def merge(node, key):
        if isinstance(node, dict):
            return {k: merge(v, pointer(key, k)) for k, v in node.items()}
        return updates[key] if key in updates else target[key][0]

    merged = merge(mapping(raw.decode('utf-8-sig')), '')
    data = (json.dumps(merged, ensure_ascii=False, indent=2) + '\n').encode()
    if len(data) > LIMIT:
        raise ValueError('Generated resource exceeds size limit')
    return data


def process(a):
    if a.command == 'discover':
        return discover(a.root)
    if not re.fullmatch(r'[A-Za-z]{2,8}(?:-[A-Za-z0-9]{1,8})*', a.locale):
        raise ValueError('Supply a hyphenated locale tag')
    if a.previous and not a.baseline:
        raise ValueError('--previous requires --baseline')
    raw = read(a.source)
    src = entries(a.source, raw)
    def load(path):
        if path.suffix != a.source.suffix:
            raise ValueError('Use matching file types')
        return read(path)
    draft = load(a.target) if a.target else None
    target = entries(a.target, draft, candidate=True) if a.target else {}
    before = entries(a.baseline, load(a.baseline)) if a.baseline else {}
    prior = entries(a.previous, load(a.previous)) if a.previous else {}
    result = dict(locale=a.locale, sourceDigest=sha256(raw).hexdigest(), count=len(src))
    if a.command in ('plan', 'generate'):
        if draft is not None:
            result['targetDigest'] = sha256(draft).hexdigest()
        tasks = []
        for key, item in sorted(src.items()):
            if key not in target:
                state = 'missing'
            elif a.baseline and key not in before:
                state = 'added'
            elif a.baseline and item != before[key]:
                state = 'changed'
            else:
                continue
            tasks.append(dict(key=key, state=state, source=item[0], current=target.get(key, (None,))[0]))
        result.update(tasks=tasks, removed=sorted(before.keys() - src.keys()),
                      extra=sorted(k for k in target.keys() - src.keys() if plural_other(k) not in src))
        if a.command == 'plan':
            return result
        draft = generate(a, raw, result, tasks, target)
        target = entries(a.out, draft, candidate=True)
        result = dict(locale=a.locale, sourceDigest=result['sourceDigest'], count=len(src),
                      updated=len(tasks), previousDigest=result['targetDigest'])
    terms = mapping(read(a.glossary).decode('utf-8-sig')) if a.glossary else {}
    if any(not k or not isinstance(v, str) or not v.strip() for k, v in terms.items()):
        raise ValueError('Glossary must map nonempty terms to required strings')
    errors, review = [], []
    for key in sorted(src.keys() | target.keys()):
        def fail(reason):
            errors.append(dict(key=key, reason=reason))
        if key not in target:
            if not key.startswith('plurals/'):
                fail('missing')
            elif plural_other(key) not in target:
                fail('missing-group')
            else:
                review.append(dict(key=key, reason='verify-locale-plural-categories'))
            continue
        reference = key if key in src else plural_other(key)
        if reference not in src:
            fail('extra')
            continue
        original, markup = src[reference]
        value, style = target[key]
        if original.strip() and not value.strip():
            fail('empty')
        if style != markup:
            fail('markup')
        if re.search(r'\{[^{}]*,\s*(?:select|plural|selectordinal)\s*,', original + value):
            fail('needs-icu-parser')
        if tokens(original) != tokens(value):
            fail('placeholder')
        if any(k in original and v not in value for k, v in terms.items()):
            fail('terminology')
        if a.baseline and src[reference] != before.get(reference) and prior.get(key) == target[key]:
            fail('stale')
        elif a.command == 'check' and a.baseline and src[reference] != before.get(reference):
            review.append(dict(key=key, reason='verify-updated-source'))
    result.update(errors=errors, review=review, targetDigest=sha256(draft).hexdigest())
    if not errors and a.out:
        if a.out.suffix != a.source.suffix:
            raise ValueError('Candidate extension mismatch')
        if a.command == 'generate' and (read(a.source) != raw or
                sha256(read(a.target)).hexdigest() != result['previousDigest']):
            raise ValueError('Source or target changed during generation')
        with a.out.open('xb') as f:
            f.write(draft)
        result['created'] = str(a.out)
    return result


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    sub.add_parser('discover').add_argument('root', type=Path)
    for mode in ['plan', 'check', 'generate']:
        p = sub.add_parser(mode)
        p.add_argument('source', type=Path)
        p.add_argument('--locale', required=True)
        p.add_argument('--baseline', type=Path)
        if mode in ('check', 'generate'):
            p.add_argument('target', type=Path)
            if mode == 'generate':
                p.add_argument('reviewed', type=Path)
                p.set_defaults(previous=None)
            else:
                p.add_argument('--previous', type=Path)
            p.add_argument('--glossary', type=Path)
            p.add_argument('--out', type=Path, required=mode == 'generate')
        else:
            p.add_argument('--target', type=Path)
            p.set_defaults(previous=None)
    try:
        result = process(parser.parse_args(argv))
    except (ValueError, OSError, KeyError, ET.ParseError, RecursionError) as exc:
        print(json.dumps({'error': str(exc)}, ensure_ascii=False), file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return int(bool(result.get('errors')))


if __name__ == '__main__':
    sys.exit(main())
