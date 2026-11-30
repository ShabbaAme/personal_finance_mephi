# Personal Finance

Консольное приложение на Java 21: пользователи, доходы и расходы, категории, месячные бюджеты, статистика и переводы.

## Запуск

Нужен JDK 21 и интернет для первой сборки. Maven и зависимости (Jackson, JUnit) загружаются автоматически. На macOS/Linux нужны `curl` или `wget`, `tar` и `shasum`/`sha512sum`; на Windows — PowerShell и `tar`.

```bash
cd /Users/gosha/personal-finance
./mvnw clean verify
java -jar /Users/gosha/personal-finance/target/personal-finance-1.0.0.jar
```

На Windows используйте `mvnw.cmd` вместо `./mvnw`. Данные сохраняются в `data/accounts.json` относительно рабочего каталога; другой каталог задаётся через `--data-dir PATH`. Один экземпляр приложения на каталог данных.

Сначала `register alice`, затем `login alice`. Пароль (8–128 символов) вводится отдельно по запросу.

## Команды

`[]` — необязательные аргументы; названия с пробелами заключайте в кавычки. Полная справка: `help`.

| Команда | Назначение |
|---|---|
| `register login`, `login login`, `logout` | Регистрация, вход, выход |
| `category add income\|expense "name"` | Создать категорию |
| `category rename income\|expense "old" "new"` | Переименовать категорию |
| `category delete income\|expense "name"`, `categories` | Удалить неиспользуемую категорию / показать список |
| `income "category" amount [date] ["note"]` | Добавить доход |
| `expense "category" amount [date] ["note"]` | Добавить расход |
| `budget set "category" amount [YYYY-MM]` | Установить или изменить бюджет |
| `budget remove "category" [YYYY-MM]` | Удалить бюджет |
| `balance`, `history` | Баланс / история операций |
| `report [YYYY-MM\|-] ["path.txt"]` | Отчёт в терминал или новый файл |
| `stats income\|expense [from to ["category" ...]]` | Статистика по периоду и категориям |
| `transfer login amount [date] ["note"]` | Перевести другому пользователю |
| `export "path.json"`, `import "path.json"` | Экспорт / замена кошелька с подтверждением |
| `help`, `exit` | Справка / сохранение и завершение |

Суммы — рубли, до двух знаков после запятой; даты — `YYYY-MM-DD`. По умолчанию дата и месяц текущие. В `stats` граница `-` снимает ограничение периода.

Пример после входа:

```text
category add income "Зарплата"
category add expense "Еда"
income "Зарплата" 10000
budget set "Еда" 1000
expense "Еда" 800
report
```

Данные сохраняются после изменений и при выходе, загружаются при входе. Импорт заменяет кошелёк; для кошельков с переводами он запрещён — резервируйте весь `accounts.json`.

## Тестирование

```bash
cd /Users/gosha/personal-finance
./mvnw test              # unit- и интеграционные тесты
./mvnw clean verify      # тесты, сборка и проверка оформления
```

Тесты используют временные файлы. GitHub Actions выполняет проверку при push и pull request.

## Модули

Исходники — в `main`, тесты — в `test`.

- `core` — модели, валидация, авторизация и финансовая логика.
- `infra` — JSON-хранилище, импорт/экспорт и хеширование паролей.
- `cli` — команды и отчёты; `Main` — запуск приложения.

Описание классов: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
