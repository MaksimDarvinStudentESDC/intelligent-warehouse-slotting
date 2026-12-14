# Мониторинг демо-стенда Warehouse Slotting

## Метрики и дашборд

1. Распакуй ZIP в корень проекта, проверь diff и запушь изменения в ветку
   `feature/epic-6-experimental-evaluation`. Дождись успешного CI и CodePipeline.
   Код приложения запускает Actuator на порту 9091 внутри Docker. AWS CodePipeline
   доставляет только приложение. Стек мониторинга устанавливается отдельно.
2. Перед установкой проверь свободное место через `df -h /`. Docker скачает
   два дополнительных образа и создаст два тома.
3. Из корня проекта в Windows PowerShell скопируй папку на EC2:

   ```powershell
   scp -i "$env:USERPROFILE\Downloads\warehouse-demo-ec2.pem" -r .\monitoring ubuntu@13.60.208.166:/home/ubuntu/
   ```

4. В SSH-сессии либо в терминале EC2 Instance Connect выполни:

   ```bash
   cd ~/monitoring
   umask 077
   if [ ! -e .env ]; then
     printf 'GRAFANA_ADMIN_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env
   fi
   chmod 600 .env
   sudo docker compose -p warehouse-monitoring config --quiet
   sudo docker compose -p warehouse-monitoring up -d
   sudo docker compose -p warehouse-monitoring ps
   ```

   Для входа в Grafana используй `admin` и значение `GRAFANA_ADMIN_PASSWORD`
   из файла `~/monitoring/.env`. Сохраняй этот файл на сервере.

5. В отдельном окне PowerShell открой SSH-туннель:

   ```powershell
   ssh -i "$env:USERPROFILE\Downloads\warehouse-demo-ec2.pem" -N -L 127.0.0.1:3001:127.0.0.1:3001 ubuntu@13.60.208.166
   ```

   Открой [Grafana](http://127.0.0.1:3001) и выбери **Dashboards → Warehouse Slotting Backend**.
   Выполни несколько запросов рекомендаций на демо-стенде и подожди два-три интервала сбора.
   На дашборде должны быть доступны scrape `up = 1`, запросы, 5xx, p95, JVM heap и CPU процесса.
   CPU самого EC2 доступен в **EC2 → Instances → Monitoring → CPU utilization**.

Проверь, что публичный [путь Actuator](https://13.60.208.166/actuator/prometheus)
возвращает 404 и порт 3001 в Security Group закрыт для внешних подключений.
Порт Prometheus не опубликован на хосте. Сбор выполняется из Docker-сети `warehouse_frontend`.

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

## Остановка мониторинга

Из `~/monitoring` выполни `sudo docker compose -p warehouse-monitoring stop`.
Тома с настройками и историей сохранятся. Публичный алерт управляется отдельно
через CloudWatch и Route 53.
