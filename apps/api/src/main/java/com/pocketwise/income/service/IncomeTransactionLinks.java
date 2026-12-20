package com.pocketwise.income.service;

import com.pocketwise.income.entity.IncomeOccurrence;
import com.pocketwise.income.entity.IncomeSource;
import com.pocketwise.income.repository.IncomeOccurrenceRepository;
import com.pocketwise.income.repository.IncomeSourceRepository;
import com.pocketwise.transaction.service.TransactionLink;
import com.pocketwise.transaction.service.TransactionLinkLookup;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tells the transaction module which transactions record received income (repositories only, no cycles). */
@Component
class IncomeTransactionLinks implements TransactionLinkLookup {

    private final IncomeSourceRepository sources;
    private final IncomeOccurrenceRepository occurrences;

    IncomeTransactionLinks(IncomeSourceRepository sources, IncomeOccurrenceRepository occurrences) {
        this.sources = sources;
        this.occurrences = occurrences;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, TransactionLink> linksFor(Collection<UUID> transactionIds) {
        List<IncomeOccurrence> linked = occurrences.findByTransactionIdIn(transactionIds);
        if (linked.isEmpty()) {
            return Map.of();
        }
        Map<UUID, IncomeSource> byId = sources.findAllByIdIncludingDeleted(
                        linked.stream().map(IncomeOccurrence::getIncomeSourceId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(IncomeSource::getId, Function.identity()));
        return linked.stream().collect(Collectors.toMap(IncomeOccurrence::getTransactionId,
                o -> new TransactionLink(TransactionLink.Type.INCOME, o.getId(), byId.get(o.getIncomeSourceId()).getName())));
    }
}
