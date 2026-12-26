# Exploratory follow-up · Stage 5

This protocol was fixed before running the follow-up. All runs use B1, B2, and frozen W1 on paired datasets with the same hash within a scenario and seed. The generator, expiry threshold, and checkpoint interval are unchanged. The start date is 2026-12-06. Fresh seeds use the offline TEST purpose.

## Relocation sensitivity

Use MEDIUM, scenario types S1–S3, and three fresh seeds per type in the range 301–309, assigned in ascending order. Run relocation caps 0, 5, 10, 25, and 1000 per checkpoint. Report paired KPI1 and KPI2 differences, and SI1 for context. Verify that KPI2 is zero at cap 0 and report whether cap 1000 binds. Cap 0 measures the placement policy with relocations disabled.

## Scale check

Use SMALL and LARGE, S1–S3, and three fresh seeds per type in the range 401–409, assigned in ascending order. Use the same seed IDs across both scales. Compare B1, B2, and W1 at cap 10, with checkpoint interval 100 arrivals. Report KPI1, KPI2, KPI1b_final and their paired differences within each scale. Report raw moves and moves per 100 arrivals to contextualize workload size. Record elapsed simulation time separately. Any pilot is excluded from the reported data.

## Operating regime map

Use the existing Stage 5 MEDIUM validation observations. For each strategy and scenario, conditional workload is placement distance plus the relocation distance multiplied by a relative relocation cost plus the pick count multiplied by KPI1b_final. Use 0–3000 picks and relative relocation cost 0–3. Plot W1 versus B2 by scenario, with a tie contour. At relocation cost 1, use the previously reported break-even counts as a rounding-level cross-check. This is a linear scenario analysis and does not simulate picking.

## Результаты чувствительности к лимиту

| Лимит | Сценарий | B1 / B2 / W1, KPI1 | B1 / B2 / W1, KPI2 | B1 / B2 / W1, SI1 (%) |
|---:|---|---:|---:|---:|
| 0 | S1 | 88.92 / 87.71 / 82.68 | 0.00 / 0.00 / 0.00 | 24.50 / 34.32 / 65.17 |
| 0 | S2 | 97.37 / 90.20 / 85.06 | 0.00 / 0.00 / 0.00 | 20.32 / 31.10 / 45.32 |
| 0 | S3 | 89.75 / 86.91 / 81.34 | 0.00 / 0.00 / 0.00 | 22.14 / 35.46 / 65.73 |
| 5 | S1 | 87.25 / 88.14 / 83.37 | 50.00 / 50.00 / 17.33 | 60.67 / 75.90 / 58.87 |
| 5 | S2 | 95.92 / 91.32 / 87.53 | 49.67 / 50.00 / 15.67 | 56.86 / 69.65 / 42.13 |
| 5 | S3 | 88.10 / 87.06 / 82.69 | 50.00 / 50.00 / 24.00 | 30.70 / 47.20 / 56.11 |
| 10 | S1 | 87.30 / 88.02 / 83.51 | 100.00 / 91.00 / 16.67 | 97.18 / 99.22 / 58.50 |
| 10 | S2 | 95.06 / 92.03 / 87.95 | 92.33 / 70.33 / 21.00 | 85.95 / 74.79 / 39.18 |
| 10 | S3 | 86.59 / 87.45 / 83.23 | 100.00 / 100.00 / 26.67 | 40.22 / 58.94 / 56.82 |
| 25 | S1 | 82.76 / 89.05 / 84.14 | 250.00 / 92.33 / 17.00 | 99.74 / 98.95 / 57.32 |
| 25 | S2 | 92.65 / 92.97 / 88.14 | 188.33 / 71.00 / 26.33 | 72.82 / 63.77 / 36.30 |
| 25 | S3 | 83.62 / 87.21 / 83.23 | 250.00 / 227.33 / 29.33 | 69.39 / 84.78 / 56.97 |
| 1000 | S1 | 80.38 / 89.05 / 84.14 | 403.67 / 92.33 / 17.00 | 96.86 / 98.95 / 57.32 |
| 1000 | S2 | 92.41 / 93.40 / 88.36 | 220.33 / 70.00 / 26.33 | 55.93 / 62.08 / 36.01 |
| 1000 | S3 | 77.29 / 87.71 / 83.23 | 488.33 / 229.00 / 29.33 | 81.67 / 81.50 / 56.97 |

Лимит 0 дал ноль релокаций во всех 27 наблюдениях. При лимите 1000 ни один чекпоинт не достиг потолка. В S1 B1 выполняла в среднем 100 релокаций при лимите 10 и 403,67 при лимите 1000. При этом её KPI1 снизился с 87,30 до 80,38, и B1 опередила W1 по KPI1 в этом сценарии. Это показывает, что эффект лимита затрагивает последующие размещения и способен менять порядок стратегий.

## Результаты SMALL

| Сценарий | B1 / B2 / W1, KPI1 | B1 / B2 / W1, KPI2 | B1 / B2 / W1, KPI1b_final |
|---|---:|---:|---:|
| S1 | 83.99 / 86.20 / 79.87 | 20.00 / 17.00 / 2.33 | 46.41 / 24.46 / 28.92 |
| S2 | 93.42 / 89.29 / 85.72 | 16.00 / 16.33 / 2.00 | 46.16 / 28.39 / 33.88 |
| S3 | 86.88 / 87.54 / 79.19 | 20.00 / 20.00 / 4.67 | 46.52 / 27.52 / 29.34 |


На SMALL для каждого сценария использовано 200 поступлений. Для сравнения числа релокаций на 100 поступлений делите KPI2 на два. Эта таблица устанавливает результат для SMALL. Результаты всех трёх масштабов теперь сопоставлены в [отдельном анализе](scale-comparison.md).

## Reproduction

Compile the backend and build its Maven dependency classpath as in the Stage 5 README. Then run the Java source launcher on `docs/stage5/Stage5Diagnostics.java` with `LIMITS`, `SCALE SMALL`, or `SCALE LARGE`. Use `SCALE LARGE 401` (or any seed 401–409) to run a single paired case. Each command emits a CSV with a header. The regime map is produced by `docs/stage5/analyze.py` when the original validation diagnostics CSV is supplied.

## Стратегия контроля и отключение критериев

Дизайн зафиксирован до запуска этой серии, после рассмотрения предыдущих результатов. Используем те же MEDIUM-снимки 301–309, лимит 10 и те же ограничения допустимости, политику релокаций и правило разрешения равных оценок. Контроль D использует только нормализованное расстояние до зоны назначения, веса 1/0/0/0. Это отличается от B1, где важна геометрия входящего потока. Дополнительно отключаем по одному критерию W1 — расстояние, класс, срок и объём. Сохраняем пропорции остальных весов, разделив их на их сумму. W1 пересчитывается в той же серии как контроль воспроизводимости. Публикуем средние парные разницы «вариант минус W1» по KPI1, KPI2 и KPI1b_final и SI1 справочно. Это разведочный анализ чувствительности к весам. Разницы включают последствия для следующих размещений и релокаций и не складываются в независимые вклады.

CSV содержит 54 наблюдения. Воспроизведённые строки W1 совпали с предыдущими результатами при лимите 10 по всем полям, кроме времени. Таблица содержит средние парные разницы по трём seed в каждом сценарии.

| Сценарий | Вариант | Δ KPI1 | Δ KPI2 | Δ KPI1b_final | Δ SI1, п.п. |
|---|---|---:|---:|---:|---:|
| S1 | D | -0.71 | -2.00 | -0.03 | -2.53 |
| S1 | W1-no-distance | +10.43 | +78.33 | -1.41 | +36.17 |
| S1 | W1-no-class | -0.00 | +1.33 | -0.01 | +0.48 |
| S1 | W1-no-expiry | -0.14 | +0.00 | +0.01 | +0.00 |
| S1 | W1-no-volume | -0.71 | -2.00 | -0.03 | -2.53 |
| S2 | D | -0.66 | -1.00 | -0.29 | +0.75 |
| S2 | W1-no-distance | +7.30 | +34.00 | -2.23 | +20.35 |
| S2 | W1-no-class | -0.03 | +0.00 | -0.04 | -0.02 |
| S2 | W1-no-expiry | -0.11 | +0.00 | -0.00 | +0.00 |
| S2 | W1-no-volume | -0.66 | -1.00 | -0.29 | +0.75 |
| S3 | D | -0.35 | -6.00 | +0.16 | -2.19 |
| S3 | W1-no-distance | +8.00 | +73.33 | -2.56 | +8.42 |
| S3 | W1-no-class | +0.01 | -0.33 | +0.25 | -0.88 |
| S3 | W1-no-expiry | -0.27 | +4.67 | -0.05 | +0.08 |
| S3 | W1-no-volume | -0.35 | -6.00 | +0.16 | -2.19 |

**Интерпретация.** На трёх seed каждого сценария отключение расстояния дало наибольшее ухудшение KPI1 (+7,30…+10,43) и KPI2 (+34…+78,33), одновременно улучшив KPI1b_final и SI1. Контроль D дал немного меньшие KPI1 и KPI2, чем W1, во всех трёх сценариях. В S3 это сопровождалось ухудшением KPI1b_final на 0,16 м/отбор и SI1 на 2,19 п.п. В наблюдаемых метриках D совпал с вариантом без объёма с точностью таблицы. Для класса и срока изменения меньше и зависят от метрики и сценария. Эти результаты показывают компромисс на данном наборе, а не универсальную полезность каждого критерия. Веса W1 в приложении и основной валидации сохранены.

## Результаты LARGE

Полный эксперимент LARGE **выполнен**: девять парных наборов, seed 401–409, 27 прогонов B1/B2/W1, по 10 000 поступлений. Исходная тройка seed 401 сохранена отдельно для прослеживаемости; полные данные — [scale-large-complete.csv](../results/scale-large-complete.csv). При cap 10 W1 снижает средний KPI1 на 5,17% / 4,26% и средний KPI2 на 81,91% / 74,59% относительно B1 / B2. KPI1b_final у W1 на 12,78% выше, чем у B2; средний SI1 у W1 ниже обеих базовых стратегий. Подробные результаты по S1–S3, сравнение масштабов, парные разницы и ограничения приведены в [scale-comparison.md](scale-comparison.md). Эксперимент остаётся разведочным; основной итог BA не изменён.

Для воспроизведения анализа критериев запустите `Stage5Diagnostics.java CRITERIA` с тем же Java classpath, что и для `LIMITS`, и сохраните stdout в `docs/results/criteria-ablation.csv`.
