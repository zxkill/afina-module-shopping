# Покупки для Афины

Личный список покупок Афины: добавление голосом и текстом, отметка купленного,
удаление, очистка и виджет на дашборде. Данные хранятся только на телефоне, в
приватной базе модуля; сеть не используется.

## Что умеет

- «Добавь молоко, хлеб и яйца в список покупок» — несколько товаров за раз.
- «Добавь 2 литра молока» — количество и единицы.
- «Что купить?» — остаток списка, сгруппированный по категориям.
- «Отметь молоко купленным», «я купил хлеб», «молоко уже куплено».
- «Верни молоко в список», «молоко не куплено».
- «Удали хлеб из списка покупок».
- «Очисти купленное» и «Очисти список покупок» (с подтверждением).
- «Повтори прошлый список» — товары из последней завершённой закупки.
- Виджет «Покупки»: остаток, прогресс, первые товары и быстрая отметка.

Модуль не использует LLM для обычных команд: фразы обрабатываются локально.
Свободные формулировки в диалоге могут вызывать те же инструменты через ядро.

## Установка

Доступна через «Возможности → Каталог модулей» в Афине Core 0.7.23 и новее.
GitHub Release содержит `module.zip` с DEX-кодом и подписанным манифестом.

## Сборка и подпись

```powershell
cd C:\Projects\AI_Jarvis\afina-core
# ядро должно быть собрано, чтобы был SDK-jar
cd source\android; .\gradlew.bat --no-daemon :app:assembleDebug; cd ..\..
$moduleDir='C:\Projects\AI_Jarvis\afina-module-shopping'
$coreSdk='C:\Projects\AI_Jarvis\afina-core\source\android\app\build\intermediates\compile_app_classes_jar\debug\bundleDebugClassesToCompileJar\classes.jar'
.\source\android\gradlew.bat --no-daemon -p scripts/module-build `
  "-PmoduleDir=$moduleDir" "-PcoreSdk=$coreSdk" "-PbuildToolsVersion=37.0.0" moduleDex

$env:AFINA_MODULE_KEY_PASSWORD=(Get-Content ..\secrets\afina-module-signing-2026.password.txt -Raw).Trim()
python scripts/package_module.py $moduleDir --key ..\secrets\afina-module-signing-2026.pem
```

Результат: `build/release/{manifest.json,manifest.sig,module.zip}`.

## Ограничения v0.1

- Один личный список на пользователя; семейного доступа и нескольких списков
  пока нет.
- Нет штрихкодов, фото, цен, рецептов и синхронизации с облаком.
- Полный список открывается действием «Список» в виджете и голосом; отдельного
  полноэкранного интерфейса у DEX-модуля пока нет.

[Контракт разработки модулей](https://github.com/zxkill/afina-core/blob/main/docs/MODULE_CONTRACT.md)
