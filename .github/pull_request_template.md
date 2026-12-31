## What and why

<!-- What does this change do, and which issue does it address? (Fixes #…) -->

## How it was verified

- [ ] `cd android && ./gradlew test :wear:lintPublicRelease :wear:assemblePublicRelease` passes
- [ ] New or changed logic has JVM tests
- [ ] Behaviour that only a watch or a car can show was checked on a device (say which watch and what you did), or is listed below as not verified

## Checklist

- [ ] No Tesla-owned material (logos, renders, 3D models, assets extracted from Tesla's apps)
- [ ] No personal data in code, tests, screenshots or logs (VIN, keys, tokens, locations)
- [ ] Commands still default to hold to confirm, unlock never becomes a single tap, and nothing new wakes the car or calls the Fleet API in the background
- [ ] User-visible text in English and Italian (`values/` and `values-it/`)
- [ ] Docs in `docs/` updated if behaviour changed

<!-- Only for a new or changed car model or render (see CONTRIBUTING.md, "Add a car model"). Delete otherwise. -->
### Car model provenance

- [ ] The geometry is my own work: no mesh, texture or render taken from Tesla, a configurator, a game or a third-party model site, not even as a starting point
- [ ] Reference photos, if any, stayed in the git-ignored `design/car-model/refs/` and are not in any committed file (including inside a `.blend`)
- [ ] No badge, logo, wordmark or lettering anywhere on the model or in the renders
- [ ] Wheels are a project design, not a copy of a Tesla wheel
- [ ] Source file (JSON or `.blend`) is committed next to the renders, and the renders were produced by `render_car.py` from it
- [ ] I can license all of it under Apache 2.0
