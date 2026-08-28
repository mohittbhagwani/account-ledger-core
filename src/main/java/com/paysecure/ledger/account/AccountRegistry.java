package com.paysecure.ledger.account;

import com.paysecure.ledger.money.Currency;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable, order-preserving set of the accounts in one replay. */
public final class AccountRegistry {

    private final Map<String, Account> byId;
    private final List<Account> ordered;

    public AccountRegistry(List<Account> accounts) {
        Map<String, Account> map = new LinkedHashMap<>();
        for (Account account : accounts) {
            if (map.put(account.id(), account) != null) {
                throw new IllegalArgumentException("duplicate account id " + account.id());
            }
        }
        this.byId = Map.copyOf(map);
        this.ordered = List.copyOf(accounts);
    }

    public Account require(String id) {
        Account account = byId.get(id);
        if (account == null) {
            throw new IllegalArgumentException("unknown account " + id);
        }
        return account;
    }

    public boolean contains(String id) {
        return byId.containsKey(id);
    }

    public Currency currencyOf(String id) {
        return require(id).currency();
    }

    public List<Account> all() {
        return ordered;
    }
}
