package com.pocketwise.bank.entity;

/** ACTIVE: syncing. NEEDS_REAUTH: the bank wants the user to sign in again. ERROR: last sync failed. REVOKED: disconnected. */
public enum ConnectionStatus { ACTIVE, NEEDS_REAUTH, ERROR, REVOKED }
