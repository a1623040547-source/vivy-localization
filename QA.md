# Verifying Localization

Use an isolated emulator. HOST points to Vivy 592.1 at `732131a54e4927de840382d7598448374ca39487`, J to org.json 20240303, APK to the stock host and INSTALLED to the updated package. Set ANDROID_HOME for SDK 36 and Build Tools 36.0.0.

```sh
python3 tools/package.py --check
# Set KOTLINC to the compiler script. Two JVMs share the XML index and reviewed template store.
bash tests/resource_memory.sh "$J"
python3 -B -m unittest discover -s tests -v
python3 -B tests/android_resources.py
python3 -B tools/localize.py discover "$HOST"
python3 -B tools/localize.py discover application/skills
python3 "$HOST/bench/skill_discovery.py" "$J" "$APK" dist/localization.patch.txt "$INSTALLED"
```

Use a disposable Custom connection to `https://10.0.2.2:39746/v1/chat/completions` on a clean emulator. Set the model to Iris, use a dummy credential and pin the test certificate digest in Advanced. The probe binds to host loopback. Remove the connection and test keys afterward.

```sh
umask 077
mkdir -p .lab
openssl req -newkey rsa:2048 -x509 -nodes -days 2 -subj /CN=10.0.2.2 -addext subjectAltName=IP:10.0.2.2 -keyout .lab/direct.key -out .lab/direct.crt
openssl x509 -in .lab/direct.crt -outform DER | shasum -a 256
python3 -B tests/chat_probe.py "$HOST" .lab/direct.crt .lab/direct.key
```

## Reference results for 0.1.0

- On Android 15 ARM64, Creator [reviewed](evidence/review.png) six changes, rejected duplicate IDs, invalid hostApi and altered specifications, then [installed](evidence/installed.png) an on-device update from 592 to local build 593. Distribution SHA-256 `cbfbd2f2f0b733e1d9faa2b6408084eb697ec55ea1fa463e8aa34019aa16ac21`. Installed APK SHA-256 `8ef607d59facdcb40594258ad422eb1896566f4ca5c8fa378186eb53ddbcd038`. After an interrupted APK transfer, the comparison used the extracted assets/source.json in a ZIP. All 310 entries matched.
- [Invalid pt_BR](evidence/invalid.png) disabled the action. Correcting it to pt-BR allowed an editable draft. Check [320 dp](evidence/narrow.png), [keyboard](evidence/keyboard.png), [1.6× text](evidence/large.png) and [scroll reachability](evidence/scroll.png).
- [One complete chat](evidence/chat-direct.png) exercised real host dispatch with scripted model decisions. After core_info, seven skill_call requests found 34 candidate files, identified six Arabic plural categories and RTL, caught a %1$d to %1$s change and measured German overflow at 110 dp. The mixed Arabic sample fitted 260 dp. The probe uses its own language fixtures.
- Unit tests cover stale digests, key sets, glossary, placeholders, XML, inventory and overwrites. AAPT2 compiled and linked French, Arabic and both Android pseudolocales.

Real model translation quality, external projects on the phone, simultaneous large text and keyboard, full RTL mirroring and physical-device fonts remain unverified.
