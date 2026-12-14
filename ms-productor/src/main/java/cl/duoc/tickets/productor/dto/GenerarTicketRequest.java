package cl.duoc.tickets.productor.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class GenerarTicketRequest {

	@NotBlank(message = "El campo 'evento' es obligatorio")
	private String evento;

	@NotBlank(message = "El campo 'usuario' es obligatorio")
	private String usuario;

	private String correoUsuario;

	@NotBlank(message = "El campo 'lugar' es obligatorio")
	private String lugar;

	@NotBlank(message = "El campo 'fechaEvento' es obligatorio")
	private String fechaEvento;

	private String categoria = "GENERAL";

	private String asiento = "SIN-ASIGNAR";

	@Min(value = 1, message = "La cantidad debe ser al menos 1")
	private Integer cantidad = 1;

	@NotNull(message = "El campo 'precioUnitario' es obligatorio")
	@DecimalMin(value = "0.01", message = "El precioUnitario debe ser mayor a 0")
	private BigDecimal precioUnitario;

	/**
	 * Campos opcionales para demostrar el enrutamiento de errores hacia la DLQ de RabbitMQ.
	 */
	private boolean simularError = false;

	/**
	 * Valores soportados: "S3", "BD", "PROCESAMIENTO".
	 */
	private String tipoErrorSimulado;

	public String getEvento() {
		return evento;
	}

	public void setEvento(String evento) {
		this.evento = evento;
	}

	public String getUsuario() {
		return usuario;
	}

	public void setUsuario(String usuario) {
		this.usuario = usuario;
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
