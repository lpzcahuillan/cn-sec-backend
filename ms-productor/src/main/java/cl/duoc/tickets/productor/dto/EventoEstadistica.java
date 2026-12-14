package cl.duoc.tickets.productor.dto;

import java.math.BigDecimal;
import java.util.Map;

public class EventoEstadistica {

	private String evento;
	private long totalReservas;
	private long totalEntradas;
	private BigDecimal ingresosTotales;
	private BigDecimal precioPromedioPorReserva;
	private Map<String, Long> reservasPorCategoria;
	private Map<String, BigDecimal> ingresosPorCategoria;
	private Map<String, Long> reservasPorEstado;

	public String getEvento() {
		return evento;
	}

	public void setEvento(String evento) {
		this.evento = evento;
	}

	public long getTotalReservas() {
		return totalReservas;
	}

	public void setTotalReservas(long totalReservas) {
		this.totalReservas = totalReservas;
	}

	public long getTotalEntradas() {
		return totalEntradas;
	}

	public void setTotalEntradas(long totalEntradas) {
		this.totalEntradas = totalEntradas;
	}

	public BigDecimal getIngresosTotales() {
		return ingresosTotales;
	}

	public void setIngresosTotales(BigDecimal ingresosTotales) {
		this.ingresosTotales = ingresosTotales;
	}

	public BigDecimal getPrecioPromedioPorReserva() {
		return precioPromedioPorReserva;
	}

	public void setPrecioPromedioPorReserva(BigDecimal precioPromedioPorReserva) {
		this.precioPromedioPorReserva = precioPromedioPorReserva;
	}

	public Map<String, Long> getReservasPorCategoria() {
		return reservasPorCategoria;
	}

	public void setReservasPorCategoria(Map<String, Long> reservasPorCategoria) {
		this.reservasPorCategoria = reservasPorCategoria;
	}

	public Map<String, BigDecimal> getIngresosPorCategoria() {
		return ingresosPorCategoria;
	}

	public void setIngresosPorCategoria(Map<String, BigDecimal> ingresosPorCategoria) {
		this.ingresosPorCategoria = ingresosPorCategoria;
	}

	public Map<String, Long> getReservasPorEstado() {
		return reservasPorEstado;
	}

	public void setReservasPorEstado(Map<String, Long> reservasPorEstado) {
		this.reservasPorEstado = reservasPorEstado;
	}
}
