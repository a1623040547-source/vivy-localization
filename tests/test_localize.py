import contextlib
import io
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from tools.localize import main


class ResourceTests(unittest.TestCase):
    def setUp(self):
        folder = TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)

    def file(self, name, data):
        p = self.root / name
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(data if isinstance(data, str) else json.dumps(data), encoding='utf-8')
        return p

    def cli(self, *args, code=0):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            actual = main(list(map(str, args)))
        self.assertEqual(code, actual, err.getvalue() + out.getvalue())
        return json.loads(err.getvalue() if code == 2 else out.getvalue())

    def test_inventory(self):
        self.file('app/res/values-b+sr+Latn/labels.xml', '<resources><string name="id">Sample</string></resources>')
        self.file('ui.kt', 'Text("Private sample")')
        self.file('application/skills/build/skill.json', {'id':'demo','name':'sample','descriptionZh':'测试'})
        self.file('build/ui.kt', 'Text("ignored")')
        self.file('i18n/region.json', {'button':'sample'})
        self.file('.env.json', {'secret':'sample'})
        (self.root / 'link.kt').symlink_to(self.root / 'ui.kt')
        result = self.cli('discover', self.root)
        self.assertEqual(sorted(item['kind'] for item in result['files']),
                         ['android', 'inline-candidate', 'json-candidate', 'skill'])
        self.assertNotIn('Private sample', str(result))
        self.assertEqual(next(x['eligible'] for x in result['files'] if x['kind']=='android'), 1)

    def test_skill_ui_and_resources(self):
        self.file('native/Page.kt', 'SkillTitle(t("Example", "Example"))')
        self.file('guide.json', {'description':'Example','entries':[{'title':'Setup','text':'Example'}]})
        rows = self.cli('discover', self.root)['files']
        self.assertEqual(sorted(r['kind'] for r in rows), ['inline-candidate','skill-resource'])
        self.assertNotIn('Example',str(rows))

    def test_plan(self):
        old = self.file('old.json', {'k':'Sample','remove':'Obsolete'})
        src = self.file('src.json', {'k':'Revised','a/b':{'~':'New'}})
        target = self.file('current.json', {'k':'Exemple','remove':'Ancien'})
        result = self.cli('plan', src, '--locale', 'fr-CA', '--baseline', old, '--target', target)
        self.assertEqual([(x['key'],x['state']) for x in result['tasks']],
                         [('/a~1b/~0','missing'),('/k','changed')])
        self.assertEqual(result['extra'], ['/remove'])
        self.assertEqual(result['removed'], ['/remove'])

    def test_reuse_after_update(self):
        src = self.file('before.json', {'title': 'Heading', 'save': 'Save'})
        overlay = self.file('fr.json', {'title': 'Mon titre', 'save': 'Enregistrer'})
        new = self.file('updated.json', {'title': 'Heading', 'save': 'Save changes'})
        def plan(path):
            return self.cli('plan', path, '--target', overlay, '--baseline', src, '--locale', 'fr')
        self.assertEqual(plan(src)['tasks'], [])
        delta = plan(new)
        self.assertEqual([row['key'] for row in delta['tasks']], ['/save'])
        pins = {k: delta[k] for k in ('locale', 'sourceDigest', 'targetDigest')}
        reviewed = self.file('approved.json', dict(pins, entries={'/save': 'Enregistrer les modifications'}))
        out = self.root / 'result.json'
        self.cli('generate', new, overlay, reviewed, '--baseline', src, '--locale', 'fr', '--out', out)
        self.assertEqual(json.loads(out.read_text())['title'], 'Mon titre')

    def test_regressions(self):
        old = self.file('old.json', {'count':'Count %1$d'})
        src = self.file('src.json', {'count':'Amount %1$d {name}', 'added':'Brand'})
        draft = self.file('draft.json', {'count':'Total %1$s','extra':'Extra'})
        glossary = self.file('terms.json', {'Amount':'Montant'})
        out = self.root / 'candidate.json'
        result = self.cli('check', src, draft, '--locale', 'fr', '--baseline', old,
                          '--previous', draft, '--glossary', glossary, '--out', out, code=1)
        self.assertEqual({x['reason'] for x in result['errors']},
                         {'placeholder','terminology','extra','missing','stale'})
        self.assertFalse(out.exists())

    def test_output_exclusive(self):
        src = self.file('src.json', {'k':'%1$s %2$04d {a} {{b}}'})
        draft = self.file('draft.json', {'k':'{{b}} %2$04d {a} %1$s'})
        initial = src.read_bytes()
        args = ['check', src, draft, '--locale', 'ar', '--out']
        self.cli(*args, src, code=2)
        self.assertEqual(initial, src.read_bytes())
        out = self.root / 'candidate.json'
        self.cli(*args, out)
        self.assertEqual(draft.read_bytes(), out.read_bytes())
        self.cli(*args, out, code=2)

    def test_android_overlay(self):
        xml = """<resources>
          <string name="skip" translatable="false">Token</string>
          <string name="welcome"><b>%s</b></string>
          <plurals name="days"><item quantity="other">%d days</item></plurals>
          <string-array name="labels"><item>Open</item></string-array>
        </resources>"""
        src = self.file('source.xml', xml)
        overlay = xml.replace('<string name="skip" translatable="false">Token</string>', '')
        draft = self.file('draft.xml', overlay.replace('</plurals>', '<item quantity="one">%d jour</item></plurals>'))
        self.cli('check', src, draft, '--locale', 'fr')
        draft.write_text(overlay.replace('<b>%s</b>', '%s'))
        result = self.cli('check', src, draft, '--locale', 'fr', code=1)
        self.assertEqual(result['errors'][0]['reason'], 'markup')
        draft.write_text(xml)
        self.cli('check', src, draft, '--locale', 'fr', code=2)

    def delta(self, src, target, changes, *options):
        plan = self.cli('plan', src, '--target', target, '--locale', 'fr', *options)
        pins = {k: plan[k] for k in ('sourceDigest', 'targetDigest', 'locale')}
        return self.file('reviewed.json', dict(pins, entries=changes))

    def test_incremental_generation(self):
        old = self.file('old.json', {'keep':'Unchanged', 'menu':{'a/b':'Before'}})
        src = self.file('src.json', {'keep':'Unchanged', 'menu':{'a/b':'After', '~':'New %d'}})
        current = self.file('current.json', {'keep':'Conservé', 'menu':{'a/b':'Avant'}})
        versions = [p.read_bytes() for p in (src, current)]
        reviewed = self.delta(src, current, {'/menu/a~1b':'Après', '/menu/~0':'Nouveau %d'},
                              '--baseline', old)
        output = self.root / 'next.json'
        args = ['generate', src, current, reviewed, '--baseline', old,
                '--locale', 'fr', '--out', output]
        result = self.cli(*args)
        self.assertEqual(result['updated'], 2)
        self.assertEqual(json.loads(output.read_text()),
                         {'keep':'Conservé', 'menu':{'a/b':'Après', '~':'Nouveau %d'}})
        self.assertEqual(versions, [p.read_bytes() for p in (src, current)])
        self.cli(*args, code=2)
        self.assertEqual(self.cli('check', src, output, '--locale', 'fr')['targetDigest'],
                         result['targetDigest'])

    def test_generation_pins_and_scope(self):
        src = self.file('src.json', {'a':'One', 'b':'Two'})
        target = self.file('current.json', {'a':'Un'})
        out = self.root / 'output.json'
        def run_bad(delta, locale='fr'):
            self.cli('generate', src, target, delta, '--locale', locale, '--out', out, code=2)
            self.assertFalse(out.exists())
        for changes in ({}, {'/a':'Override', '/b':'Deux'}, {'/b':'Deux', '/c':'Three'},
                        {'/b':False}):
            run_bad(self.delta(src, target, changes))
        delta = self.delta(src, target, {'/b':'Deux'})
        run_bad(delta, 'es')
        src.write_text('{"a":"One","b":"Revised"}')
        run_bad(delta)
        delta = self.delta(src, target, {'/b':'Révisé'})
        target.write_text('{"a":"Un!"}')
        run_bad(delta)

    def test_generation_validates_before_writing(self):
        src = self.file('src.json', {'a':'Count %d'})
        target = self.file('current.json', {})
        glossary = self.file('glossary.json', {'Count':'Total'})
        output = self.root / 'next.json'
        for value, code in [('Total %s', 1), ('Nombre %d', 1), ('', 1), ('Total %d', 0)]:
            delta = self.delta(src, target, {'/a':value})
            self.cli('generate', src, target, delta, '--locale', 'fr',
                     '--glossary', glossary, '--out', output, code=code)
            self.assertEqual(output.exists(), code == 0)
        self.assertEqual(json.loads(output.read_text()), {'a':'Total %d'})

    def test_reject(self):
        for name, text in [('dup.json','{"k":"a","k":"b"}'),
                           ('bad.xml','<!DOCTYPE x><resources/>'),
                           ('mixed.json','{"count":3}'),
                           ('skill.json','{"id":"app"}')]:
            self.cli('plan', self.file(name, text), '--locale', 'de', code=2)
        source = self.file('a.json', {'title':'{n, plural, other{#}}'})
        self.cli('check', source, source, '--locale','fr', code=1)
        self.cli('plan', source, '--locale','fr_CA', code=2)


if __name__ == '__main__':
    unittest.main()
