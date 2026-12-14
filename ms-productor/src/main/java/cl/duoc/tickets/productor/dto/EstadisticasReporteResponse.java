package cl.duoc.tickets.productor.dto;

import java.math.BigDecimal;
import java.util.List;

public class EstadisticasReporteResponse {

	private String fechaReporte;
	private String fuenteDatos;
	private String bucketS3;
	private int totalEventos;
	private long totalReservas;
	private long totalEntradas;
	private BigDecimal ingresosTotales;
	private List<EventoEstadistica> estadisticasPorEvento;

	public String getFechaReporte() {
		return fechaReporte;
	}

	public void setFechaReporte(String fechaReporte) {
		this.fechaReporte = fechaReporte;
	}

	public String getFuenteDatos() {
		return fuenteDatos;
	}

	public void setFuenteDatos(String fuenteDatos) {
		this.fuenteDatos = fuenteDatos;
	}

	public String getBucketS3() {
		return bucketS3;
	}

	public void setBucketS3(String bucketS3) {
		this.bucketS3 = bucketS3;
	}

	public int getTotalEventos() {
		return totalEventos;
	}

	public void setTotalEventos(int totalEventos) {
		this.totalEventos = totalEventos;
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

	public List<EventoEstadistica> getEstadisticasPorEvento() {
		return estadisticasPorEvento;
	}

	public void setEstadisticasPorEvento(List<EventoEstadistica> estadisticasPorEvento) {
		this.estadisticasPorEvento = estadisticasPorEvento;
	}
}
