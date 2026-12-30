# Автопарк · импорт данных, нарушения и отчёты

Сервис принимает шесть видов CSV, проверяет строки и сохраняет данные в PostgreSQL.
Для каждой отклонённой строки он возвращает номер, поле, код ошибки и причину.
При повторной загрузке корректные записи пропускаются как дубликаты.
Сервис показывает карточки машин, водителей и рейсов, находит девять видов нарушений и формирует пять отчётов в JSON и CSV.

**Стек** — Java 21, Spring Boot, Spring JDBC, PostgreSQL и Gradle.

## Запуск

В корне проекта выполните команду с установленным Docker Compose.

```sh
docker compose up --build
```

Когда приложение запустится, откройте [GET /health](http://localhost:8000/health).
На новой базе все шесть счётчиков равны нулю. Команда `docker compose down`
останавливает сервис и базу. Данные хранятся в томе PostgreSQL и доступны после следующего запуска.

<details>
<summary>Запуск без Docker на Windows</summary>

Понадобятся JDK 21, запущенный PostgreSQL и созданная база.
В PowerShell укажите адрес своей базы. В примере пользователь `app` подключается к базе `app`.

```powershell
$env:DATABASE_URL = 'postgresql://app:app@localhost:5432/app'
.\gradlew.bat bootRun
```

Таблицы создаются при запуске. Переменная `PORT` задаёт порт сервиса, по умолчанию 8000.
В Linux и macOS используйте `./gradlew bootRun` с переменной окружения `DATABASE_URL`.

</details>

## Первый импорт за минуту

Откройте второе окно PowerShell. На пустой базе этот пример добавляет одну машину.
Команда создаёт временный CSV с тремя записями и отправляет его сервису.

```powershell
$csv = @'
vehicle_id,plate,brand,model,type,year,fuel_type,base_consumption_l_100km,odometer_km,last_service_odometer_km,service_interval_km,license_category,status
V-101,А123ВС77,ГАЗ,Соболь,car,2021,petrol,9.5,12000,10000,10000,B,active
V-101,А123ВС77,ГАЗ,Соболь,car,2021,petrol,9.5,12000,10000,10000,B,active
V-102,,ГАЗ,Соболь,car,2021,petrol,9.5,8000,,10000,B,active
'@
$file = New-TemporaryFile
Set-Content -LiteralPath $file.FullName -Value $csv -Encoding utf8
curl.exe -sS -F "file=@$($file.FullName);filename=vehicles.csv" http://localhost:8000/import/vehicles
```

Заголовок занимает строку 1. В строке 2 находится новая машина, в строке 3 повторяется её идентификатор, а в строке 4 пустой госномер. Сервис возвращает HTTP 200 и результат обработки.

```json
{
  "total": 3,
  "accepted": 1,
  "rejected": 1,
  "skipped": 1,
  "errors": [
    {
      "row": 4,
      "field": "plate",
      "code": "REQUIRED_FIELD_MISSING",
      "message": "Заполните обязательное поле"
    }
  ]
}
```

Повторите последнюю команду `curl.exe`. Теперь `accepted` равно 0, `skipped` равно 2, а строка 4 снова появится в `errors`. В базе останется одна машина.

## API

- `GET /health` возвращает `status` и количество сохранённых записей по каждому набору в `records`.
- `POST /import/{dataset}` принимает файл UTF-8 до 4 МБ в поле `file` формы `multipart/form-data`. Первая строка содержит имена колонок. Порядок колонок может меняться.

| Набор в порядке загрузки | Что хранится | Ключ для проверки повторов |
| --- | --- | --- |
| `vehicles` | Машины | `vehicle_id` |
| `drivers` | Водители | `driver_id` |
| `waybills` | Путевые листы | `waybill_id` |
| `fuel_norms` | Сезонные коэффициенты | `fuel_type` и `season` |
| `fuel_records` | Заправки | `record_id` |
| `maintenance` | ТО и ремонты | `maintenance_id` |

Загрузите машины и водителей до путевых листов. Сервис проверяет ссылки на них.
Если один госномер указан у двух разных машин, вторая запись получает `UNIQUE_VIOLATION`.
Такое же правило действует для номеров водительских удостоверений.

Для обработанного файла выполняется равенство `total = accepted + rejected + skipped`.
Ошибки всего запроса возвращают HTTP 400 в виде
`{"error":{"code":"EMPTY_FILE","message":"Файл пуст"}}`.
Возможные коды — `UNKNOWN_DATASET`, `FILE_REQUIRED`, `INVALID_ENCODING`, `EMPTY_FILE` и `MISSING_COLUMNS`.

## Справочники

| Список | Карточка | Фильтры | Сортировка |
| --- | --- | --- | --- |
| `GET /vehicles` | `/vehicles/{id}` | `status`, `type`, `fuel_type` | По номеру машины |
| `GET /drivers` | `/drivers/{id}` | `status` | По номеру водителя |
| `GET /waybills` | `/waybills/{id}` | `vehicle_id`, `driver_id`, `from`, `to` | По выезду, затем по номеру листа |

В ответе списка `items` содержит текущую страницу, а `total` — число записей после фильтрации на всех страницах.
Параметр `limit` задаёт размер страницы от 1 до 1000 (по умолчанию 100), `offset` — число пропускаемых записей (по умолчанию 0).
Даты задаются в формате `YYYY-MM-DD`, обе границы включены. У путевых листов фильтруется дата выезда.
Неизвестный номер карточки даёт HTTP 404 `NOT_FOUND`, ошибка значения фильтра или пагинации — HTTP 400 `INVALID_PARAMETER`.

```powershell
Invoke-RestMethod 'http://localhost:8000/vehicles?status=active&type=truck&limit=5' | ConvertTo-Json -Depth 5
Invoke-RestMethod 'http://localhost:8000/drivers/D-001'
Invoke-RestMethod 'http://localhost:8000/waybills?vehicle_id=V-003&from=2025-01-01&to=2025-01-31'
```

## Отчёты

У каждого отчёта есть два формата. По умолчанию ответ содержит имя отчёта `report`, параметры `params` и массив строк `rows`. Параметр `format=csv` возвращает таблицу в UTF-8 с теми же колонками. Пустое значение занимает пустое поле, а `details` содержит JSON.

| GET | Параметры | Содержание и порядок |
| --- | --- | --- |
| `/reports/fuel` | `year`, `month` | Пробег, норма, заправки, отклонение и перерасход по номеру машины |
| `/reports/maintenance-due` | `as_of` | Состояние ТО на конец дня по возрастанию оставшегося пробега и номера машины |
| `/reports/violations` | Необязательные `type`, `from`, `to` | Нарушения по времени события, типу, субъекту и связанному объекту |
| `/reports/utilization` | `year`, `month` | Дни на линии, в ремонте и в простое, доля дней на линии по номеру машины |
| `/reports/drivers` | `year`, `month` | Рейсы, пробег и нарушения по номеру водителя |

Год задаётся в пределах 2000–2100, месяц — 1–12, даты — в формате `YYYY-MM-DD`.
При ошибке параметра сервис возвращает HTTP 400 `INVALID_PARAMETER` до расчётов.

```powershell
$baseUrl = 'http://localhost:8000/reports'
(Invoke-RestMethod "$baseUrl/fuel?year=2025&month=2").rows
(Invoke-RestMethod "$baseUrl/maintenance-due?as_of=2025-04-06").rows
(Invoke-RestMethod "$baseUrl/utilization?year=2025&month=3").rows
curl.exe -fsS "$baseUrl/drivers?year=2025&month=9&format=csv" -o drivers-report.csv
```

- Топливо учитывается по месяцу выезда и месяцу заправки. Если для рейса нет сезонного коэффициента, отчёт за этот месяц возвращает HTTP 422 `FUEL_NORM_MISSING`.
- Для активных машин механик видит пробег от последнего завершённого планового ТО. При отрицательном остатке статус равен `overdue`, при остатке до 10 % интервала включительно — `due_soon`, в остальных случаях — `ok`.
- Использование парка учитывает все календарные дни, которые затронул рейс или ремонт. День с обоими событиями исключается из простоя один раз. В пустом месяце у каждой активной машины все дни считаются простоем.
- В сводке водителей учитываются пересечения рейсов одного водителя, неподходящая категория и просроченные права. В выборку попадают водители с рейсами за указанный месяц.

### Нарушения

`GET /reports/violations` возвращает объект с именем отчёта `report`, фильтрами `params` и массивом `rows`.
Параметры `type`, `from` и `to` можно комбинировать. Сервис сначала учитывает историю рейсов и ТО,
затем отбирает нарушения по дате события. Для топлива это первое число месяца.

```powershell
$report = Invoke-RestMethod 'http://localhost:8000/reports/violations?type=ODOMETER_GAP&from=2025-04-01&to=2025-06-30'
$report.rows | ConvertTo-Json -Depth 5
```

| Тип | Когда появляется запись |
| --- | --- |
| `VEHICLE_OVERLAP` | Два рейса одной машины пересекаются по времени |
| `DRIVER_OVERLAP` | Водитель одновременно участвует в двух рейсах |
| `LICENSE_CATEGORY_MISMATCH` | Требуемой категории машины нет в списке категорий водителя |
| `LICENSE_EXPIRED` | Срок прав истёк до дня выезда |
| `ODOMETER_GAP` | Относительно конца предыдущего листа показание уменьшилось либо выросло более чем на 5 км |
| `VEHICLE_DECOMMISSIONED` | В рейс вышла списанная машина |
| `VEHICLE_IN_MAINTENANCE` | Рейс пересекает ТО или ремонт, включая незакрытые работы |
| `MAINTENANCE_OVERDUE` | Конечный пробег впервые превысил интервал после последнего планового ТО |
| `FUEL_OVERRUN` | За месяц заправлено больше 110 % расчётной нормы |

Время возвращения исключено из интервала рейса. Совпадение возвращения и следующего выезда допустимо.
В расчёте топлива летний коэффициент применяется с апреля по октябрь включительно, зимний — с ноября по март.
При нулевом пробеге и положительной заправке процент отклонения равен `null`.
Если хотя бы одному рейсу не хватает коэффициента, общий отчёт и фильтр `FUEL_OVERRUN`
возвращают HTTP 422 `FUEL_NORM_MISSING`. Другие типы доступны отдельно.

[CatalogRepository](src/main/java/ru/x5/practice/fleet/catalog/CatalogRepository.java) выполняет фильтрацию и пагинацию в PostgreSQL.
[ViolationService](src/main/java/ru/x5/practice/fleet/reports/ViolationService.java) сопоставляет рейсы и рассчитывает нарушения.
[ServiceHistory](src/main/java/ru/x5/practice/fleet/reports/ServiceHistory.java) отслеживает работы по каждой машине.
[ReportRepository](src/main/java/ru/x5/practice/fleet/reports/ReportRepository.java) выбирает данные из PostgreSQL и группирует их для отчётов.
[ReportController](src/main/java/ru/x5/practice/fleet/reports/ReportController.java) проверяет параметры и передаёт данные для экспорта в [ReportCsv](src/main/java/ru/x5/practice/fleet/reports/ReportCsv.java).

## Как читать код

Начните с метода [ImportService.load](src/main/java/ru/x5/practice/fleet/imports/ImportService.java).
Он связывает приём файла, проверку строк и запись в базу.

| Класс | За что отвечает |
| --- | --- |
| [ImportController](src/main/java/ru/x5/practice/fleet/imports/ImportController.java) | Получает запрос, проверяет имя набора, наличие файла и UTF-8 |
| [Dataset](src/main/java/ru/x5/practice/fleet/imports/Dataset.java) | Задаёт колонки, необязательные значения и ключи таблиц |
| [CsvReader](src/main/java/ru/x5/practice/fleet/imports/CsvReader.java) | Разбирает строки, включая кавычки, запятые внутри поля и переносы строк |
| [RowValidator](src/main/java/ru/x5/practice/fleet/imports/RowValidator.java) | Проверяет формат, значения, связи между полями и ссылки на справочники |
| [ImportRepository](src/main/java/ru/x5/practice/fleet/imports/ImportRepository.java) | Читает справочники и записывает строки в таблицы из [schema.sql](src/main/resources/schema.sql) |
| [HealthController](src/main/java/ru/x5/practice/fleet/HealthController.java) и [Db](src/main/java/ru/x5/practice/fleet/Db.java) | Возвращают количество записей одним SQL-запросом |

Справочники читаются один раз на файл. Сервис отправляет данные в базу партиями до 500 записей.
Весь импорт выполняется в одной транзакции. При сбое записи PostgreSQL отменяет изменения этого запроса.
Ошибка отдельной строки попадает в ответ, а обработка остальных продолжается.
Два импорта одного набора выполняют запись по очереди.

## Проверка

### Тесты проекта

Для тестов укажите `DATABASE_URL` отдельной тестовой базы PostgreSQL и запустите
`.\gradlew.bat test` в Windows или `./gradlew test` в Linux и macOS.
Сборка приложения — `./gradlew bootJar`. Для сборки без сети зависимости должны быть в кэше Gradle.

### Открытый набор X5

Распакуйте `fleet-materials.zip` рядом с корнем репозитория. Программа проверки ожидает
`../fleet/checker/check.py` и `../fleet/datasets/public/truth.json`.
Запустите сервис на **пустой базе**. Если пробовали пример выше, используйте отдельную базу для проверки.
Выполните из корня проекта с Python 3.10 или новее:

```sh
python -m pip install -r ../fleet/checker/requirements.txt
python ../fleet/checker/check.py --url http://127.0.0.1:8000 --dataset ../fleet/datasets/public
```

Программа сама отправляет файлы. Этап «Контракт данных» покрывает группу `import.*`.
Для этапа «Нарушения» смотрите также `api.entities` и `reports.violations.*`.
На открытом наборе найдены все 41 нарушение, включая 11 за второй квартал 2025 года.
Для этапа «Отчёты» проверяются контрольные даты, содержание строк, порядок, заголовки CSV, пустые периоды, ошибки параметров и время ответа. При запуске через `--url` проверка перезапуска Docker пропускается.

| Результат на открытом наборе | Количество |
| --- | ---: |
| Проверки импорта | 9 из 9 |
| Сохранённые записи | 14 166 |
| Отклонённые строки | 30 |
| Пропущенные дубликаты | 12 |

### Допущения при проверке строк

Часть границ определена по примерам открытого набора. В `RowValidator` приняты
год выпуска 1990–2026, пробег 0–2 000 000 км и сезонный коэффициент 0,5–2 включительно.
Время окончания должно быть позже начала. Для незавершённого обслуживания время окончания можно оставить пустым.
