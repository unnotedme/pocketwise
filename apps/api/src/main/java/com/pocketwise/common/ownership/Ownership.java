package com.pocketwise.common.ownership;

/**
 * Who can see a record. PRIVATE: its owner only. SHARED: its owner, plus (read-only) the active
 * members of the household it is shared with. Membership never widens access to PRIVATE records.
 */
public enum Ownership {
    PRIVATE,
    SHARED
}
