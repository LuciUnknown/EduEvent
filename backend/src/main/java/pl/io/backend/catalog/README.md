# Moduł Katalogu i Wyszukiwania Wydarzeń (`pl.io.backend.catalog`)

Moduł odpowiada za część systemu widoczną dla gościa: przeglądanie katalogu wydarzeń, wyszukiwanie po nazwie i filtrowanie wyników. **Nie ma własnych tabel w bazie danych** – dane o wydarzeniach pobiera od modułu wydarzeń, a liczbę zapisów od modułu zapisów. Ulubione wydarzenia są w `localStorage` przeglądarki.

## Struktura pakietów

| Pakiet | Zawartość |
|---|---|
| `catalog.api` | `CatalogController` (endpointy REST dla gościa) |
| `catalog.api.dto` | `SearchRequestDTO`, `CatalogFilter`, `SortCriteria`, `EventCardDTO`, `AvailabilityDTO`, `CatalogStateDTO` |
| `catalog.enums` | `SortField`, `AvailabilityStatus`, `ViewMode` |
| `catalog.service` | `CatalogService` (tworzy liste EventCardDTO), `SearchService` (wyszukiwanie + filtry), `AvailabilityService` (dostępność miejsc), `SortService` (sortowanie) |
| `catalog.integration.required` | **wymagane przez moduł**: `ReservationReader`, `ReservationType` |
| `catalog.config` | `CatalogConfiguration` – bean'y awaryjne, gdy brakuje integracji |

Moduł nie udostępnia innym modułom własnych interfejsów Javy – udostępnia endpointy REST oraz (przez `GET /api/catalog/filters`) opis swoich filtrów, z którego może skorzystać moduł kalendarza i harmonogramu.

## Konfiguracja

Wystarczy uruchomić aplikację (`BackendApplication`). Moduł rejestruje się sam, bo:

1. `SearchService` potrzebuje `EventProvider` – wystawia go moduł wydarzeń (`EventQueryService`).
2. `CatalogService` potrzebuje `UserProvider` – wystawia go moduł użytkowników (`UserService`).
3. `AvailabilityService` potrzebuje `ReservationReader` – działa bean awaryjny z `CatalogConfiguration` (zerowa liczba zapisów, więc status zawsze `AVAILABLE`).

## Co moduł wymaga od innych (`integration.required`)

### `ReservationReader` – liczba zapisów

```java
int countReservations(UUID eventId, ReservationType type);
```

Moduł zapisów (PR #7) jest już zmerge'owany – wystarczy, że jego team doda `@Component` delegujący na `RegistrationQueryPort.getOccupancyStats(eventId)`. Wtedy bean przestaje być używany i licznik miejsc zaczyna pokazywać prawdziwe dane.

### Nazwa kategorii na karcie

Karta ma pole `categoryName`, ale moduł wydarzeń w `EventInfo` zwraca na razie wyłącznie identyfikatory (`categoryIds: Set<UUID>`), więc nazwy nie ma z czego wziąć – aktualnie `categoryName` jest `null`. Wystarczy, że moduł 2 doda do `EventInfo` nazwę kategorii (np. `Set<CategoryInfo>`), a katalog zacznie ją pokazywać.

## Endpointy REST

| Metoda i adres | Opis | Kod OK |
|---|---|---|
| `GET /api/catalog/events` | karty wydarzeń, wszystkie filtry działają łącznie | 200 |
| `GET /api/catalog/filters` | opis filtrów, sortowania i trybów wyświetlania | 200 |
| `GET /api/catalog/availability-statuses` | dozwolone statusy dostępności | 200 |

Parametry `GET /api/catalog/events`:

| Parametr | Typ | Uwagi |
|---|---|---|
| `query` | String | fragment nazwy, wyszukiwanie od 3 znaków, bez różnicy wielkości liter |
| `dateFrom`, `dateTo` | data `RRRR-MM-DD` | zakres dat, `dateTo` wchodzi do zakresu w całości |
| `categoryId` | UUID | kategoria |
| `organizerId` | UUID | organizator |
| `placeId` | UUID | miejsce (miasto/adres) – id z `GET /api/places` modułu 2 |
| `sort` | `DATE` / `ALPHABETICAL` / `AVAILABILITY` | bez parametru zostaje kolejność z modułu 2 (po dacie) |
| `ascending` | boolean | kierunek sortowania, domyślnie `true` |

Przykład: `GET /api/catalog/events?query=kon&dateFrom=2026-03-01&placeId=...&sort=AVAILABILITY`

## Karta wydarzenia (`EventCardDTO`)

| Pole | Typ | Uwagi |
|---|---|---|
| `eventId` | UUID | id z modułu 2 |
| `name` | String | nazwa wydarzenia |
| `startDate`, `endDate` | Instant (UTC) | frontend pokazuje godziny w `Europe/Warsaw` |
| `categoryName` | String | `null` gdy brak kategorii |
| `placeName` | String | nazwa miejsca |
| `ownerName` | String | imię i nazwisko organizatora |
| `bannerUrl` | String | adres obrazka (załącznik typu `BANNER`) |
| `availability` | `AvailabilityDTO` | `limit`, `taken`, `free`, `status` |
| `favorite` | boolean | ulubione są w `localStorage` |

## Dostępność miejsc

`AvailabilityService` liczy `free = limit - taken` i przydziela status:

| Warunek | Status |
|---|---|
| `taken >= limit` albo `limit = 0` | `FULL` |
| zajęte co najmniej 90% miejsc | `ALMOST_FULL` |
| pozostałe | `AVAILABLE` |

## Testy

`SearchServiceTest`, `AvailabilityServiceTest`, `SortServiceTest` – testy jednostkowe z podstawionymi implementacjami interfejsów, bez bazy danych:

```
mvn -Dtest="pl.io.backend.catalog.**" test
```
