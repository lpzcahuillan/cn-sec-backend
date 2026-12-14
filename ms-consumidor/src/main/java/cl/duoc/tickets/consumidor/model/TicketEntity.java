package cl.duoc.tickets.consumidor.model;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "tickets")
public class TicketEntity {

	@Id
	@Column(length = 40)
	private String id;

	@Column(name = "codigo_validacion", nullable = false, length = 64)
	private String codigoValidacion;

	@Column(nullable = false, length = 200)
	private String evento;

	@Column(name = "evento_slug", nullable = false, length = 200)
	private String eventoSlug;

	@Column(nullable = false, length = 150)
	private String usuario;

	@Column(name = "usuario_slug", nullable = false, length = 150)
	private String usuarioSlug;

	@Column(name = "correo_usuario", length = 150)
	private String correoUsuario;

	@Column(nullable = false, length = 200)
	private String lugar;

	@Column(name = "fecha_evento", nullable = false, length = 60)
	private String fechaEvento;

	@Column(nullable = false, length = 50)
	private String categoria;

	@Column(nullable = false, length = 50)
	private String asiento;

	@Column(nullable = false)
	private Integer cantidad;

	@Column(name = "precio_unitario", nullable = false, precision = 12, scale = 2)
	private BigDecimal precioUnitario;

	@Column(name = "precio_total", nullable = false, precision = 12, scale = 2)
	private BigDecimal precioTotal;

	@Column(nullable = false, length = 30)
	private String estado;

	@Column(name = "en_s3", nullable = false)
	private boolean enS3;

	@Column(name = "s3_bucket", length = 150)
	private String s3Bucket;

	@Column(name = "s3_key_pdf", length = 350)
	private String s3KeyPdf;

	@Column(name = "s3_key_metadata", length = 200)
	private String s3KeyMetadata;

	@Column(name = "tamano_pdf_bytes")
	private Long tamanoPdfBytes;

	@Column(name = "fecha_creacion", length = 60)
	private String fechaCreacion;

	@Column(name = "fecha_actualizacion", length = 60)
	private String fechaActualizacion;

	public TicketEntity() {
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

	public Long getTamanoPdfBytes() {
		return tamanoPdfBytes;
	}

	public void setTamanoPdfBytes(Long tamanoPdfBytes) {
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
