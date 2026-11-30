package org.application.service;

import org.application.entity.Item;
import org.application.repo.ItemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional(readOnly = true)
public class ItemService {

    private final ItemRepository itemRepository;

    public ItemService(ItemRepository itemRepository) {
        this.itemRepository = itemRepository;
    }

    public List<Item> getActiveItems(Long organizationId) {
        return itemRepository
                .findAllByOrganization_IdAndActiveTrueOrderByNameAsc(
                        organizationId);
    }

    public List<String> getActiveItemNames(Long organizationId) {
        return getActiveItems(organizationId)
                .stream()
                .map(Item::getName)
                .toList();
    }
}