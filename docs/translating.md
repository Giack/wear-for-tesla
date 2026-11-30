# Come tradurre

This is the guide for adding a language to the watch app. "Come tradurre" is Italian for "how to translate".

## What you translate

The English source is `android/wear/src/main/res/values/strings.xml`. It has 200 translatable `<string>` entries and 4 `<plurals>`, plus 6 entries marked `translatable="false"` (`app_name`, `model_3`, `model_y`, `channel_ble`, `channel_cloud`, `temperature`) that stay as they are.

Do not edit `values/`, `values-it/` or `values-es/`. Spanish landed in [#45](https://github.com/Giack/wear-for-tesla/pull/45) and is a good shape to look at.

## Steps

1. Copy `values/strings.xml` to `values-xx/strings.xml`, where `xx` is the [Android language code](https://developer.android.com/guide/topics/resources/providing-resources#AlternativeResources) (`pt`, `nl`, `nb`, `pl`, ...).
2. Translate every `<string>` and `<plurals>` that is not `translatable="false"`.
3. Keep each `name`, every placeholder and the plural quantities exactly as in English. The placeholders in use are `%1$s`, `%1$d`, `%1$.1f`, `%1$.2f`, `%1$.0f`, `%2$.0f`, `%2$s`, `%3$s`, `%4$s` and `%d`. A wrong placeholder crashes the formatted text at runtime.
4. Check it from `android/`:

    ```sh
    ./gradlew :wear:lintPublicRelease
    ```

    In `android/wear/build.gradle.kts`, `MissingTranslation`, `ExtraTranslation`, `StringFormatMatches` and `StringFormatInvalid` are errors. `HardcodedStringsTest` only compares English with Italian, so lint is what covers a new language.
5. On a watch or emulator set to your language, walk through onboarding, the home screen, hold to confirm and Settings, and add screenshots to the pull request.

## Languages that need a volunteer

| Language | Issue |
|---|---|
| German (`values-de`) | [#23](https://github.com/Giack/wear-for-tesla/issues/23) |
| French (`values-fr`) | [#24](https://github.com/Giack/wear-for-tesla/issues/24) |
| Portuguese (`values-pt`) | [#PT](https://github.com/Giack/wear-for-tesla/issues/PT) |
| Dutch (`values-nl`) | [#NL](https://github.com/Giack/wear-for-tesla/issues/NL) |
| Norwegian Bokmål (`values-nb`) | [#NB](https://github.com/Giack/wear-for-tesla/issues/NB) |
| Polish (`values-pl`) | [#PL](https://github.com/Giack/wear-for-tesla/issues/PL) |

Another language? Open an issue first, or just send the pull request.

## More

- [CONTRIBUTING.md](https://github.com/Giack/wear-for-tesla/blob/main/CONTRIBUTING.md#add-a-language), the full rules for pull requests.
- All [good first issues](https://github.com/Giack/wear-for-tesla/labels/good%20first%20issue).
- The [Contributors](contributors.md) page.
