"""Compile and link temporary, synthetic resources using the Android SDK."""
from pathlib import Path
from tempfile import TemporaryDirectory
import os, subprocess, sys

sdk=Path(os.environ['ANDROID_HOME'])
aapt=sdk/'build-tools/36.0.0/aapt2'
cli=Path(__file__).resolve().parents[1]/'tools/localize.py'
with TemporaryDirectory() as folder:
    root=Path(folder)
    res=root/'res'
    for name in ['values','values-fr','values-ar']:
        (res/name).mkdir(parents=True)
    source=res/'values/strings.xml'
    def table(title):
        return '<resources><string name="items">'+title+' %1$d</string></resources>'
    source.write_text(table('Items'))
    for tag, title in [('fr','Articles'),('ar','عناصر')]:
        draft=root/(tag+'.xml')
        draft.write_text(table(title))
        subprocess.run([sys.executable,cli,'check',source,draft,'--locale',tag,'--out',
                        res/('values-'+tag)/'strings.xml'],check=True)
    manifest=root/'AndroidManifest.xml'
    manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="test.synthetic.locale"><application android:supportsRtl="true" android:label="@string/items"/></manifest>')
    flat=root/'flat.zip'
    apk=root/'compiled.apk'
    subprocess.run([aapt,'compile','--dir',res,'-o',flat,'--pseudo-localize'],check=True)
    subprocess.run([aapt,'link','--manifest',manifest,'-I',sdk/'platforms/android-36/android.jar','-o',apk,flat],check=True)
    config=subprocess.check_output([aapt,'dump','configurations',apk],text=True)
    print(config)
    assert {'fr','ar','en-rXA','ar-rXB'} <= set(config.split())
