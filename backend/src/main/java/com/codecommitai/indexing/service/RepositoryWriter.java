package com.codecommitai.indexing.service;

import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ConcurrentModificationException;
import java.util.UUID;

/** A later operation fences off unfinished publications by earlier writers. */
@Service
public class RepositoryWriter {
    public record Ticket(UUID repositoryId, long epoch) {}
    private final JdbcTemplate db;

    private final EntityManager em;

    public RepositoryWriter(JdbcTemplate db, EntityManager em) {
        this.db = db;
        this.em = em;
    }

    @Transactional
    public Ticket begin(UUID repositoryId) {
        long epoch = db.queryForObject("update repositories set writer_epoch=writer_epoch+1 " +
                "where id=? returning writer_epoch", Long.class, repositoryId);
        // A previous HTTP-stage read may be in the open request persistence context.
        // Begin a new writer's observations after its claim and fencing update.
        em.clear();
        return new Ticket(repositoryId, epoch);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(Ticket ticket) {
        long current = db.queryForObject("select writer_epoch from repositories where id=? for update",
                Long.class, ticket.repositoryId());
        if (current != ticket.epoch()) throw new ConcurrentModificationException("Repository writer superseded");
    }
}
