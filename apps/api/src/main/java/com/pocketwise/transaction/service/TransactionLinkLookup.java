package com.pocketwise.transaction.service;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Implemented by modules that record transactions (bills, income) so the transaction module can
 * show and protect those links without depending on them.
 */
public interface TransactionLinkLookup {
    Map<UUID, TransactionLink> linksFor(Collection<UUID> transactionIds);
}
