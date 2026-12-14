package cl.duoc.tickets.consumidor.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.duoc.tickets.consumidor.model.TicketEntity;

public interface TicketRepository extends JpaRepository<TicketEntity, String> {
}
