# AGENTS.md — afina-module-shopping

Личный список покупок AFINA Core. Модуль владеет своей SQLite-базой, не ходит
в сеть и не содержит доменного кода в ядре.

## Что важно

- `manifest.json`: id `shopping`, version `0.1.1`, `minServerVersion` `0.7.23`,
  `requiresUser: true`, entryPoint `dev.afina.modules.shopping.EntryPoint`.
  У инструментов есть `title` для панели и промпта.
- Инструменты: `shopping_add`, `shopping_list`, `shopping_check`,
  `shopping_delete`, `shopping_clear`, `shopping_repeat`.
- База: `module-data/shopping/<userId>/shopping.db`; таблица `shopping_items`.
  Один личный список, `archived_at` отделяет прошлые закупки.
- Парсер обычных команд — `ShoppingParser`, категории — `ShoppingCategories`.
  Не добавляй фразы в `IntentRouter` ядра: только `triggers` манифеста.
- Виджет `shopping.list` реализован через `WidgetModule`; он показывает остаток,
  прогресс и до трёх действий. Полный список — действие «Список».
- Все операции только для владельца: `authorize()` отклоняет `userId == null`.
- Не логируй содержимое списка, не передавай его в сеть и не добавляй
  `network` в permissions.

## Сборка

```powershell
cd C:\Projects\AI_Jarvis\afina-core
cd source\android; .\gradlew.bat --no-daemon :app:assembleDebug; cd ..\..
$moduleDir='C:\Projects\AI_Jarvis\afina-module-shopping'
$coreSdk='C:\Projects\AI_Jarvis\afina-core\source\android\app\build\intermediates\compile_app_classes_jar\debug\bundleDebugClassesToCompileJar\classes.jar'
.\source\android\gradlew.bat --no-daemon -p scripts/module-build `
  "-PmoduleDir=$moduleDir" "-PcoreSdk=$coreSdk" "-PbuildToolsVersion=37.0.0" moduleDex
```

DEX: `build/dex/classes.dex`.

## Подпись и релиз

```powershell
cd C:\Projects\AI_Jarvis\afina-core
$env:AFINA_MODULE_KEY_PASSWORD=(Get-Content ..\secrets\afina-module-signing-2026.password.txt -Raw).Trim()
python scripts/package_module.py ..\afina-module-shopping --key ..\secrets\afina-module-signing-2026.pem
```

1. Подними `version` в `manifest.json` (патч для фиксов, минор для нового
   пользовательского функционала).
2. Собери DEX и подпиши; проверь `build/release/manifest.json`.
3. Закоммить, поставь тег `v<version>`, запушь `main` и тег.
4. Создай GitHub Release с `manifest.json`, `manifest.sig`, `module.zip`.
5. Обнови `afina-core/modules/registry.json` и запушь `main`.

## Проверка

- Установи модуль через каталог панели или
  `POST /v1/integrations/catalog/shopping/install`.
- Текст: «добавь молоко в список покупок» → `shopping.add`; «что купить» →
  `shopping.list`; «я купил молоко» → `shopping.check`; «удали молоко из списка
  покупок» → `shopping.delete`.
- Виджет: добавь «Покупки» на дашборд; проверь остаток, «✓ товар», «Список»,
  «Очистить».
- Негативные сценарии: пустой список, повторное добавление, неоднозначное
  название, гость без пользователя.

## Документация

1. `README.md` этого репозитория.
2. `afina-core/docs/MODULE_CONTRACT.md` — полный контракт модулей.
3. `afina-core/docs/INTEGRATIONS.md` — каталог, установка, подпись.
