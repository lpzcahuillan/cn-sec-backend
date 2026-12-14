package cl.duoc.tickets.consumidor.dto;

import java.math.BigDecimal;

public class TicketGeneracionMessage {

	private String ticketId;
	private String codigoValidacion;
	private String evento;
	private String eventoSlug;
	private String usuario;
	private String usuarioSlug;
	private String correoUsuario;
	private String lugar;
	private String fechaEvento;
	private String categoria;
	private String asiento;
	private Integer cantidad;
	private BigDecimal precioUnitario;
	private BigDecimal precioTotal;
	private String fechaSolicitud;
	private boolean simularError;
	private String tipoErrorSimulado;

	public TicketGeneracionMessage() {
	}

	public String getTicketId() {
		return ticketId;
	}

	public void setTicketId(String ticketId) {
		this.ticketId = ticketId;
	}

	public String getCodigoValidacion() {
		return codigoValidacion;
	}

	public void setCodigoValidacion(String codigoValidacion) {
		this.codigoValidacion = codigoValidacion;
	}

	public String getEvento() {
		return evento;
	}

	public void setEvento(String evento) {
		this.evento = evento;
	}

	public String getEventoSlug() {
		return eventoSlug;
	}

	public void setEventoSlug(String eventoSlug) {
		this.eventoSlug = eventoSlug;
	}

	public String getUsuario() {
		return usuario;
	}

	public void setUsuario(String usuario) {
		this.usuario = usuario;
	}

	public String getUsuarioSlug() {
		return usuarioSlug;
	}

	public void setUsuarioSlug(String usuarioSlug) {
		this.usuarioSlug = usuarioSlug;
	}

	public String getCorreoUsuario() {
		return correoUsuario;
	}

	public void setCorreoUsuario(String correoUsuario) {
		this.correoUsuario = correoUsuario;
	}

	public String getLugar() {
		return lugar;
	}

	public void setLugar(String lugar) {
		this.lugar = lugar;
	}

	public String getFechaEvento() {
		return fechaEvento;
	}

	public void setFechaEvento(String fechaEvento) {
		this.fechaEvento = fechaEvento;
	}

	public String getCategoria() {
		return categoria;
	}

	public void setCategoria(String categoria) {
		this.categoria = categoria;
	}

	public String getAsiento() {
		return asiento;
	}

	public void setAsiento(String asiento) {
		this.asiento = asiento;
	}

	public Integer getCantidad() {
		return cantidad;
	}

	public void setCantidad(Integer cantidad) {
		this.cantidad = cantidad;
	}

	public BigDecimal getPrecioUnitario() {
		return precioUnitario;
	}

	public void setPrecioUnitario(BigDecimal precioUnitario) {
		this.precioUnitario = precioUnitario;
	}

	public BigDecimal getPrecioTotal() {
		return precioTotal;
	}

	public void setPrecioTotal(BigDecimal precioTotal) {
		this.precioTotal = precioTotal;
	}

	public String getFechaSolicitud() {
		return fechaSolicitud;
	}

	public void setFechaSolicitud(String fechaSolicitud) {
		this.fechaSolicitud = fechaSolicitud;
	}

	public boolean isSimularError() {
		return simularError;
	}

	public void setSimularError(boolean simularError) {
		this.simularError = simularError;
	}

	public String getTipoErrorSimulado() {
		return tipoErrorSimulado;
	}

	public void setTipoErrorSimulado(String tipoErrorSimulado) {
		this.tipoErrorSimulado = tipoErrorSimulado;
	}
}
