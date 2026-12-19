# Review-service

REST API для подачи и рассмотрения кредитных заявок. Клиент создаёт заявку и отслеживает её статус, сотрудник принимает решение об одобрении или отказе.

## Возможности

- Регистрация и аутентификация с JWT, роли `USER` и `ADMIN`.
- Подача заявки с проверкой суммы, срока и описания. Начальный статус — `SUBMITTED`.
- Просмотр собственных заявок клиентом и заявок на рассмотрении сотрудником.
- Однократное принятие решения (`APPROVED` или `REJECTED`) с атомарным обновлением в PostgreSQL. Повторное решение возвращает `409 Conflict`.
- Ротация refresh-токенов, хранение их хэшей и отзыв всех refresh-токенов пользователя при обнаружении повторного использования.
- Идемпотентное создание заявок по ключу запроса с проверкой хэша данных и ежедневной очисткой ключей старше семи дней.
- Документация API в Swagger UI.

## Стек

Java 21, Spring Boot, Spring Security, Spring Data JPA, PostgreSQL 17, Flyway, MapStruct, Maven, Docker Compose, OpenAPI, JUnit Jupiter, Testcontainers.

## Запуск

Потребуются JDK 21 и Docker с Docker Compose. В проекте есть Maven Wrapper.

1. Создайте файл `.env` в корне проекта.

   ```dotenv
   POSTGRES_DB=review_service
   POSTGRES_USER=review_service
   POSTGRES_PASSWORD=local_dev_password
   JWT_SECRET=replace_with_generated_secret
   ```

   Сгенерируйте значение для `JWT_SECRET` командой `openssl rand -hex 32` и вставьте его в `.env`. Файл уже добавлен в `.gitignore`.

2. Запустите PostgreSQL.

   ```bash
   docker compose up -d --wait postgres
   ```

3. Запустите приложение.

   ```bash
   ./mvnw spring-boot:run
   ```

   Flyway автоматически применит миграции базы данных.

Swagger UI доступен по адресу [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html), спецификация OpenAPI — [/v3/api-docs](http://localhost:8080/v3/api-docs). PostgreSQL доступен локально на порту `55432`.

## API

| Метод | Путь | Назначение |
| --- | --- | --- |
| POST | `/api/auth/register` | Регистрация клиента |
| POST | `/api/auth/login` | Получение пары токенов |
| POST | `/api/auth/refresh` | Обновление пары токенов |
| POST | `/api/auth/logout` | Отзыв refresh-токена |
| POST | `/api/applications` | Создание заявки |
| GET | `/api/applications` | Список своих заявок |
| GET | `/api/applications/{id}` | Просмотр заявки |
| PUT | `/api/applications/{id}` | Обновление своей заявки |
| DELETE | `/api/applications/{id}` | Удаление своей заявки |
| GET | `/api/applications/pending` | Список заявок на рассмотрении (ADMIN) |
| PATCH | `/api/applications/{id}/decision` | Принятие решения (ADMIN) |

Access-токен действует 15 минут, refresh-токен — 30 дней. При обновлении используется новый refresh-токен. Защищённые запросы требуют заголовок `Authorization: Bearer <accessToken>`.

## Демонстрационный сценарий

Все запросы можно выполнить через Swagger UI.

### 1. Регистрация и подача заявки

Вызовите `POST /api/auth/register`, затем `POST /api/auth/login` с теми же данными.

```json
{
  "username": "demo-client",
  "password": "LocalDemo2026!"
}
```

Скопируйте `accessToken` из ответа и вставьте его в поле **Authorize**. Вызовите `POST /api/applications` с заголовком `Idempotency-Key: loan-demo-1` и телом запроса.

```json
{
  "amount": 100000,
  "month": 12,
  "text": "Покупка автомобиля"
}
```

Ответ содержит ID заявки, статус `SUBMITTED` и HTTP-код `201 Created`. Повтор запроса с тем же ключом и данными вернёт исходный ответ. Использование ключа с другими данными вернёт `422`.

### 2. Решение сотрудника

Зарегистрируйте второго пользователя с именем `demo-employee`. Для локальной демонстрации присвойте ему роль сотрудника.

```bash
docker compose exec -T postgres sh -c 'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"' <<'SQL'
UPDATE users SET role = 'ADMIN' WHERE username = 'demo-employee';
SQL
```

Войдите под сотрудником и замените токен в Swagger. Вызовите `GET /api/applications/pending`, затем `PATCH /api/applications/{id}/decision`, подставив ID созданной заявки.

```json
{
  "status": "APPROVED"
}
```

Для отказа используйте статус `REJECTED` и заполните `rejectReason`. Повторное принятие решения вернёт `409 Conflict`.

### 3. Проверка результата

Верните токен клиента и вызовите `GET /api/applications/{id}`. Статус заявки изменится на `APPROVED`.

## Тестирование

```bash
./mvnw test
```

Интеграционные тесты используют MockMvc и отдельный контейнер PostgreSQL через Testcontainers. Для их запуска нужен работающий Docker. Запуск приложения и базы через Docker Compose для тестов не требуется.

Тесты проверяют подачу заявки и валидацию данных, разграничение доступа, принятие решения при конкурентных запросах, работу refresh-токенов, идемпотентность при обычных и параллельных запросах и очистку ключей.
