"""Build a single Creator patch from tracked or untracked package source."""
import pathlib, subprocess, shutil, sys, tempfile
root = pathlib.Path(__file__).resolve().parents[1]
folder = 'application/skills/localization'
with tempfile.TemporaryDirectory() as tmp:
    shutil.copytree(root / folder, pathlib.Path(tmp) / folder)
    def git(*args):
        return subprocess.check_output(['git', *args], cwd=tmp)
    git('init', '-q')
    git('add', folder)
    patch = git('diff','--cached','--no-color','--no-ext-diff','--abbrev=12')
dest = root / 'dist/localization.patch.txt'
if '--check' in sys.argv:
    if dest.read_bytes() != patch:
        raise SystemExit('Refresh the patch')
else:
    dest.parent.mkdir(exist_ok=True)
    dest.write_bytes(patch)
