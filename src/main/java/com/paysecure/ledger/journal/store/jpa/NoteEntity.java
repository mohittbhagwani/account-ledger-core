package com.paysecure.ledger.journal.store.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "journal_note")
public class NoteEntity {

    @Id
    private long seq;

    @Column(nullable = false, length = 2000)
    private String text;

    protected NoteEntity() {
    }

    public NoteEntity(long seq, String text) {
        this.seq = seq;
        this.text = text;
    }

    public long getSeq() {
        return seq;
    }

    public String getText() {
        return text;
    }
}
