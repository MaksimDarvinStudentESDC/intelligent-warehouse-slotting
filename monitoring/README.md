# Мониторинг Warehouse Slotting

Стек запускается отдельно от приложения. Docker Compose сохраняет данные в именованных томах. При обновлении используй прежнее имя проекта мониторинга, чтобы подключить существующие тома и сохранить пароль Grafana.

## Локальная проверка в Windows

Распакуй папку `monitoring` в корень репозитория и запусти из PowerShell. Если приложение поднято с явным именем Compose-проекта, используй то же имя во всех командах для приложения.

```powershell
docker compose up -d --wait
$app = docker compose config --format json | ConvertFrom-Json
$env:WAREHOUSE_APP_PROJECT = $app.name
$env:WAREHOUSE_APP_NETWORK = $app.networks.frontend.name
Set-Location monitoring
```

При первом запуске задай `GRAFANA_ADMIN_PASSWORD` в локальном `.env`. При обновлении используй прежний пароль Grafana. Запусти стек под прежним именем проекта, если он уже создан.

```powershell
docker compose -p warehouse-monitoring-local config --quiet
docker compose -p warehouse-monitoring-local up -d
docker compose -p warehouse-monitoring-local ps
```

Открой [Grafana](http://127.0.0.1:3001), войди как `admin`. На дашборде **Warehouse Slotting Backend** дождись `up = 1`. Метрики Linux-хоста проверяются отдельно на EC2.

## Tracing (Tempo)

The monitoring stack also includes Warehouse Tempo, a private OTLP HTTP receiver and trace data source. See [distributed tracing](../docs/architecture/distributed-tracing.md) for sampling, local and EC2 verification, trace-to-log correlation, resource requirements and limitations. Preserve the existing monitoring project and volumes when updating.

## Метрики и логи на EC2

Перенеси обновлённую папку `monitoring` на EC2, сохранив существующий `.env`. На сервере стандартные имена приложения уже заданы в Compose. При нестандартных именах укажи `WAREHOUSE_APP_PROJECT` и `WAREHOUSE_APP_NETWORK` в `.env`.

```bash
cd ~/monitoring
df -h /
umask 077
if [ ! -e .env ]; then
  printf 'GRAFANA_ADMIN_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env
fi
chmod 600 .env
sudo docker compose -p warehouse-monitoring --profile linux-host config --quiet
sudo docker compose -p warehouse-monitoring --profile linux-host up -d
sudo docker compose -p warehouse-monitoring --profile linux-host ps
```

Открой SSH-туннель к порту Grafana `3001` и дашборд **Warehouse Host**. После нескольких интервалов сбора появятся загрузка CPU, использование памяти и корневого диска EC2. Grafana привязана к loopback. Остальные сервисы мониторинга доступны внутри сети Compose.

Alloy читает stdout/stderr backend через Docker API. Доступ к Docker socket даёт широкие полномочия даже при bind mount `:ro`. Используй этот стек на доверенном Docker-хосте. Сбор ограничен метками проекта и сервиса backend. Loki хранит логи 72 часа.

## Проверка поиска по логам

Выполни расчёт рекомендации через UI. В Grafana открой **Explore → Warehouse Loki** и выбери **Last 15 minutes**:

```logql
{service="warehouse-backend"} | json | event="recommendation.calculation"
```

Скопируй `request_id` из записи и добавь фильтр `| request_id="<значение>"`. Для импорта CSV и подтверждения размещения подставь `csv_import.submission` и `placement.confirmation`. JSON разбирается во время запроса. `request_id` остаётся полем записи.

## Проверка оповещения

Правило срабатывает, если Prometheus не получает метрики backend в течение минуты. По умолчанию Alertmanager отправляет webhook в локальный `alert-receiver`, который показывает статусы `firing` и `resolved` в логах.

На **локальном** стенде после появления `up = 1` перейди в корень проекта приложения и временно останови только backend:

```powershell
docker compose stop backend
docker compose -f monitoring/docker-compose.yml -p warehouse-monitoring-local logs -f alert-receiver
```

После получения `firing` выйди из просмотра логов через Ctrl+C и запусти `docker compose start backend`. Повтори просмотр и дождись `resolved`. На каждый переход отведи до нескольких минут.

Для внешней доставки задай `ALERT_WEBHOOK_URL_FILE` как абсолютный путь к локальному файлу с HTTPS URL получателя, который принимает JSON Alertmanager. Храни файл вне репозитория, обеспечь его чтение пользователем контейнера Alertmanager и пересоздай только сервис `alertmanager`. Внешняя доставка подтверждается получением уведомления на стороне получателя. Встроенный webhook подтверждает прохождение оповещения внутри стека.

## Внешний HTTPS-алерт AWS

Выбран Route 53 Health Check с CloudWatch и SNS. Проверка выполняется вне EC2,
поэтому она может обнаружить недоступность самого инстанса. Она проверяет маршрут
Nginx → frontend по HTTPS. Доступность API контролируется отдельно через сбор
Actuator и проверки после деплоя. Для этого шага требуется доступ к созданию
Route 53 Health Checks и SNS в AWS-проекте. Перед созданием сверь
[тарифы Health Checks](https://aws.amazon.com/route53/pricing/).

1. В AWS Console открой **Route 53 → Health checks → Create health check**.
2. Выбери **Endpoint**, **IP address**, протокол **HTTPS**, IP **13.60.208.166**,
   порт **443**, путь **/healthz**. Оставь стандартный интервал и установи
   **Failure threshold = 3**. Назови проверку `warehouse-demo-https`.
3. Включи уведомление при переходе проверки в unhealthy. Выбери новый SNS topic
   и введи свой email. Подтверди подписку письмом AWS. Если форма не предлагает
   создание алерта, найди метрику `HealthCheckStatus` своей проверки в
   **CloudWatch → Metrics → Route 53** в **US East (N. Virginia)** и создай
   alarm на значение ниже 1 с уведомлением через SNS в том же регионе.
4. Дождись **Healthy**. Для проверки одного уведомления временно замени
   путь проверки на `/api/auth/me`. Этот маршрут возвращает 401 без входа.
   Дождись статуса **ALARM** и письма, затем верни `/healthz` и проверь
   восстановление **Healthy**. Приложение при этой проверке продолжает работать.

## Остановка

В папке `monitoring` выполни `docker compose -p <имя-проекта> --profile linux-host stop`. Данные сохранятся в томах.
