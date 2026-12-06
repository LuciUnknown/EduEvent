package pl.io.backend.catalog.service;

import org.springframework.stereotype.Service;
import pl.io.backend.catalog.api.dto.CatalogFilter;
import pl.io.backend.catalog.api.dto.EventCardDTO;
import pl.io.backend.catalog.api.dto.SearchRequestDTO;
import pl.io.backend.catalog.api.dto.SortCriteria;
import pl.io.backend.event.domain.enums.AttachmentType;
import pl.io.backend.event.integration.provided.EventInfo;
import pl.io.backend.users.api.UserInfo;
import pl.io.backend.users.api.UserProvider;

import java.util.List;
import java.util.UUID;

@Service
public class CatalogService {

    private final SearchService searchService;
    private final AvailabilityService availabilityService;
    private final SortService sortService;
    private final UserProvider userProvider;

    public CatalogService(SearchService searchService, AvailabilityService availabilityService,
                          SortService sortService, UserProvider userProvider) {
        this.searchService = searchService;
        this.availabilityService = availabilityService;
        this.sortService = sortService;
        this.userProvider = userProvider;
    }

    public List<EventCardDTO> getEvents(String query, CatalogFilter filter, SortCriteria sort) {
        List<EventInfo> events = searchService.search(new SearchRequestDTO(query, filter, sort));
        List<EventCardDTO> cards = events.stream().map(this::toCard).toList();
        return sortService.sort(cards, sort);
    }

    private EventCardDTO toCard(EventInfo event) {
        return new EventCardDTO(
                event.id(),
                event.name(),
                event.startDate(),
                event.endDate(),
                categoryName(event),
                event.placeName(),
                ownerName(event.ownerId()),
                bannerUrl(event),
                availabilityService.compute(event),
                false
        );
    }

    // Modul 2 zwraca na razie tylko identyfikatory kategorii (EventInfo.categoryIds) - nazwy nie ma
    private String categoryName(EventInfo event) {
        return null;
    }

    private String ownerName(UUID ownerId) {
        if (ownerId == null) {
            return null;
        }
        return userProvider.findUser(ownerId)
                .map(CatalogService::fullName)
                .orElse(null);
    }

    private static String fullName(UserInfo user) {
        String name = (user.firstName() + " " + user.lastName()).trim();
        return name.isEmpty() ? user.username() : name;
    }

    private String bannerUrl(EventInfo event) {
        if (event.attachments() == null) {
            return null;
        }
        return event.attachments().stream()
                .filter(attachment -> attachment.type() == AttachmentType.BANNER)
                .map(EventInfo.AttachmentInfo::url)
                .findFirst()
                .orElse(null);
    }
}
