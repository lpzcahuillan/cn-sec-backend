package cl.duoc.azuread.ejemplo.model;

import java.math.BigDecimal;

public class Ticket {

	private String id;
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
	private int cantidad;
	private BigDecimal precioUnitario;
	private BigDecimal precioTotal;
	private String estado;
	private boolean enS3;
	private String s3Bucket;
	private String s3KeyPdf;
	private String s3KeyMetadata;
	private long tamanoPdfBytes;
	private String fechaCreacion;
	private String fechaActualizacion;

	public Ticket() {
	}

	public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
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

	public int getCantidad() {
		return cantidad;
	}

	public void setCantidad(int cantidad) {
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

	public String getEstado() {
		return estado;
	}

	public void setEstado(String estado) {
		this.estado = estado;
	}

	public boolean isEnS3() {
		return enS3;
	}

	public void setEnS3(boolean enS3) {
		this.enS3 = enS3;
	}

	public String getS3Bucket() {
		return s3Bucket;
	}

	public void setS3Bucket(String s3Bucket) {
		this.s3Bucket = s3Bucket;
	}

	public String getS3KeyPdf() {
		return s3KeyPdf;
	}

	public void setS3KeyPdf(String s3KeyPdf) {
		this.s3KeyPdf = s3KeyPdf;
	}

	public String getS3KeyMetadata() {
		return s3KeyMetadata;
	}

	public void setS3KeyMetadata(String s3KeyMetadata) {
		this.s3KeyMetadata = s3KeyMetadata;
	}

	public long getTamanoPdfBytes() {
		return tamanoPdfBytes;
	}

	public void setTamanoPdfBytes(long tamanoPdfBytes) {
		this.tamanoPdfBytes = tamanoPdfBytes;
	}

	public String getFechaCreacion() {
		return fechaCreacion;
	}

	public void setFechaCreacion(String fechaCreacion) {
		this.fechaCreacion = fechaCreacion;
	}

	public String getFechaActualizacion() {
		return fechaActualizacion;
	}

	public void setFechaActualizacion(String fechaActualizacion) {
		this.fechaActualizacion = fechaActualizacion;
	}
}
