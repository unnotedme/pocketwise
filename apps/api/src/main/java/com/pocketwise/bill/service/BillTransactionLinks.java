package com.pocketwise.bill.service;

import com.pocketwise.bill.entity.Bill;
import com.pocketwise.bill.entity.BillOccurrence;
import com.pocketwise.bill.entity.BillPayment;
import com.pocketwise.bill.repository.BillOccurrenceRepository;
import com.pocketwise.bill.repository.BillPaymentRepository;
import com.pocketwise.bill.repository.BillRepository;
import com.pocketwise.transaction.service.TransactionLink;
import com.pocketwise.transaction.service.TransactionLinkLookup;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Tells the transaction module which transactions record bill payments (repositories only, no cycles). */
@Component
class BillTransactionLinks implements TransactionLinkLookup {

    private final BillRepository bills;
    private final BillOccurrenceRepository occurrences;
    private final BillPaymentRepository payments;

    BillTransactionLinks(BillRepository bills, BillOccurrenceRepository occurrences, BillPaymentRepository payments) {
        this.bills = bills;
        this.occurrences = occurrences;
        this.payments = payments;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, TransactionLink> linksFor(Collection<UUID> transactionIds) {
        List<BillPayment> linked = payments.findByTransactionIdIn(transactionIds);
        if (linked.isEmpty()) {
            return Map.of();
        }
        Map<UUID, BillOccurrence> occById = occurrences.findAllById(
                        linked.stream().map(BillPayment::getBillOccurrenceId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(BillOccurrence::getId, Function.identity()));
        Map<UUID, Bill> billById = bills.findAllByIdIncludingDeleted(
                        occById.values().stream().map(BillOccurrence::getBillId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Bill::getId, Function.identity()));
        Map<UUID, TransactionLink> out = new HashMap<>();
        for (BillPayment p : linked) {
            BillOccurrence o = occById.get(p.getBillOccurrenceId());
            out.put(p.getTransactionId(), new TransactionLink(TransactionLink.Type.BILL_PAYMENT, o.getId(),
                    billById.get(o.getBillId()).getName()));
        }
        return out;
    }
}
