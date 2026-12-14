package cl.duoc.tickets.productor.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.duoc.tickets.productor.model.TicketEntity;

public interface TicketRepository extends JpaRepository<TicketEntity, String> {
}
