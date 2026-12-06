# Moduł Zarządzania Wydarzeniami (`pl.io.backend.event`)

Moduł odpowiada za cały cykl życia wydarzenia w EduEvent: tworzenie (także jako szkic), edycję, publikację, zmiany statusu, odwołanie, duplikowanie i usuwanie. Przechowuje też miejsca wydarzeń oraz pliki wydarzenia (baner i załączniki). Na zewnątrz udostępnia dane o wydarzeniach przez interfejs `EventProvider`. Do działania potrzebuje dwóch implementacji: sprawdzania ról użytkownika (`UserProvider`) i wysyłania powiadomień o zmianach (`NotificationSender`).

## Struktura pakietów

| Pakiet | Zawartość |
|---|---|
| `event.domain` | encje JPA: `Event`, `Place`, `EventRequirement`, `EventAttachment`, `EventAttachmentData` |
| `event.domain.enums` | `EventStatus`, `RequirementType`, `AttachmentType` |
| `event.repository` | dostęp do bazy danych i  filtrowanie parametrów wydarzeń odbieranych przez inne moduły |
| `event.service` | logika biznesowa: EventService (zmiany), EventQueryService (odczyt), PlaceService, EventStatusUpdater |
| `event.service.exception` | wyjątki modułu (mapowane na kody HTTP) |
| `event.scheduling` | `EventStatusScheduler`, automatyczne zmiany statusu co minutę |
| `event.api` | kontrolery REST, obsługa błędów, DTO (`event.api.dto`) |
| `event.integration.provided` | **kontrakt udostępniany przez moduł**: `EventProvider`, `EventInfo`, `EventFilter` |
| `event.integration.required` | **kontrakt wymagany przez moduł**: `UserProvider`, `NotificationSender` (+ tymczasowe implementacje) |

Z zewnątrz należy korzystać wyłącznie z `event.integration.provided`. Encje, repozytoria i serwisy są wewnętrzne i mogą się zmieniać.

## Konfiguracja

Żeby moduł działał, wystarczy:

1. Uruchomić bazę: `docker compose up -d`.
2. Uruchomić aplikację (`BackendApplication`).

Nic więcej nie trzeba ustawiać. Warto wiedzieć:

- Dane są w bazie PostgreSQL `eduevent`.
- Każde id to `UUID`
- Plik (np. baner) może mieć najwyżej 5 MB.
- Co minutę aplikacja sama zmienia statusy wydarzeń, które się zaczęły albo skończyły.
- Wszystkie endpointy można przeklikać na stronie `http://localhost:8080/swagger-ui/index.html`.

## Statusy wydarzenia

| Status | Znaczenie |
|---|---|
| `DRAFT` | szkic, widoczny tylko dla właściciela i administratora |
| `PUBLISHED` | opublikowane, widoczne dla wszystkich |
| `REGISTRATION_OPEN` | zapisy otwarte |
| `REGISTRATION_CLOSED` | zapisy zamknięte |
| `IN_PROGRESS` | trwa (ustawiane automatycznie po dacie rozpoczęcia) |
| `ENDED` | zakończone (automatycznie po dacie zakończenia) |
| `CANCELLED` | odwołane przez organizatora |
| `ARCHIVED` | w archiwum (automatycznie 7 dni po zakończeniu albo ręcznie) |

Zmiany wykonywane przez organizatora: `DRAFT → PUBLISHED`, `PUBLISHED → REGISTRATION_OPEN / REGISTRATION_CLOSED`, `REGISTRATION_OPEN ↔ REGISTRATION_CLOSED`, `ENDED → ARCHIVED`, `CANCELLED → ARCHIVED`. Odwołać można wydarzenie w statusie `PUBLISHED`, `REGISTRATION_OPEN`, `REGISTRATION_CLOSED` lub `IN_PROGRESS`.

Zapisy na wydarzenie są przewidziane tylko w statusie `REGISTRATION_OPEN`. Limit miejsc to pole `limit` w `EventInfo`.

## Co moduł udostępnia (`integration.provided`)

```java
EventInfo getEvent(UUID eventId);
List<EventInfo> getEvents(EventFilter filters);
```

- `getEvent` zwraca jedno wydarzenie. Dla szkicu albo nieistniejącego id rzuca `EventNotFoundException`.
- `getEvents` zwraca listę posortowaną po dacie rozpoczęcia. `null` albo `EventFilter.none()` oznacza brak filtrów. Bez podanych statusów szkice są pomijane.

`EventFilter` (każde pole może być `null`, wtedy nie filtruje):

| Pole | Znaczenie |
|---|---|
| `text` | fragment nazwy |
| `from`, `to` | zakres dat |
| `categoryId` | kategoria |
| `ownerId` | organizator |
| `placeId` | miejsce |
| `statuses` | zbiór statusów |

`EventInfo` (rekord, tylko do odczytu):

| Pole | Typ | Uwagi |
|---|---|---|
| `id` | UUID | |
| `name`, `description`, `agenda` | String | `description` i `agenda` mogą być `null` |
| `limit` | int | liczba miejsc |
| `startDate`, `endDate` | Instant | UTC |
| `ownerId` | UUID | id organizatora |
| `status` | EventStatus | |
| `placeId`, `placeName`, `placeAddress` | UUID / String | `null`, jeśli brak miejsca |
| `categoryIds` | Set\<UUID> | id kategorii |
| `requirements` | List\<RequirementInfo> | `type` (`ALL_IN`, `ADULT_ONLY`, `STUDENTS`, `FIELD_OF_STUDY`) i opcjonalne `value` (np. nazwa kierunku) |
| `attachments` | List\<AttachmentInfo> | `id`, `type` (`BANNER` / `FILE`), `fileName`, `contentType`, `size`, `description`, `url` do pobrania pliku |

## Czego moduł oczekuje (`integration.required`)

### `UserProvider`: role użytkownika

```java
boolean hasRole(UUID userId, String role);   // role: UserProvider.ORGANIZER, UserProvider.ADMIN
```

### `NotificationSender`: powiadomienia o zmianach

```java
void sendNotification(UUID eventId, EventNotificationType type, String message);
```

| Typ | Kiedy jest wysyłany |
|---|---|
| `EVENT_RESCHEDULED` | zmieniono datę opublikowanego wydarzenia |
| `EVENT_CANCELLED` | wydarzenie zostało odwołane |

Moduł przekazuje id wydarzenia, typ i treść. Ustalenie adresatów (np. osób zapisanych na wydarzenie) należy do implementacji `NotificationSender`. Tymczasowo działa `TemporaryNotificationSender`, który tylko zapisuje powiadomienie w logu.

## Endpointy REST

| Metoda i adres | Opis | Kod OK |
|---|---|---|
| `GET /api/events` | lista z filtrami (`text`, `from`, `to`, `categoryId`, `ownerId`, `placeId`, `status`) | 200 |
| `GET /api/events/mine` | wydarzenia zalogowanego organizatora (admin widzi wszystkie) | 200 |
| `GET /api/events/{id}` | szczegóły (szkic tylko dla właściciela i admina) | 200 |
| `GET /api/events/{id}/duplicate` | dane do formularza kopii, nic nie zapisuje | 200 |
| `POST /api/events` | utworzenie i publikacja | 201 |
| `POST /api/events/drafts` | zapis szkicu | 201 |
| `PUT /api/events/{id}` | edycja | 200 |
| `DELETE /api/events/{id}` | usunięcie (tylko przed zakończeniem) | 204 |
| `POST /api/events/{id}/publish` | publikacja szkicu | 200 |
| `PATCH /api/events/{id}/status` | zmiana statusu, treść `{"status": "REGISTRATION_OPEN"}` | 200 |
| `POST /api/events/{id}/cancel` | odwołanie wydarzenia (wysyła powiadomienie `EVENT_CANCELLED`) | 200 |
| `POST /api/events/{id}/archive` | archiwizacja zakończonego lub odwołanego wydarzenia | 200 |
| `POST /api/events/{eventId}/attachments` | wysłanie pliku (`multipart/form-data`: `file`, `type`, `description`) | 201 |
| `GET /api/events/{eventId}/attachments/{attachmentId}` | pobranie pliku (bajty z bazy, właściwy `Content-Type`) | 200 |
| `DELETE /api/events/{eventId}/attachments/{attachmentId}` | usunięcie pliku | 204 |
| `GET /api/places` | lista miejsc | 200 |
| `POST /api/places` | dodanie miejsca (organizator lub admin) | 201 |

## Obsługa błędów

Wyjątki są w `pl.io.backend.event.service.exception`. Kod wywołujący `EventProvider` w Javie dostaje je bezpośrednio, a klient REST dostaje odpowiedź w formacie Problem Details (`status`, `title`, `detail`):

| Wyjątek | Kod HTTP | Kiedy |
|---|---|---|
| `EventNotFoundException` | 404 | brak wydarzenia/pliku albo szkic oglądany przez osobę bez uprawnień |
| `EventAccessDeniedException` | 403 | brak roli albo cudze wydarzenie |
| `EventValidationException` | 400 | niepoprawne dane (np. data w przeszłości, zły typ pliku) |
| `EventStateException` | 409 | operacja niedozwolona w obecnym statusie |
| błędy pól formularza | 400 | dodatkowo pole `errors`: nazwa pola → komunikat |
| plik większy niż 5 MB | 413 | |
