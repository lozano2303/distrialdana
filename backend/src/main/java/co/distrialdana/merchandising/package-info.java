/**
 * Mercadeo (merchandising): la ruta base de cada mercaderista y, más adelante, el calendario, las ausencias y las
 * planillas. Un mercaderista es una cuenta de security con ese rol, y los clientes son de customers; aquí solo se guardan
 * sus identificadores. Hexagonal (ADR-018).
 */
@org.springframework.modulith.ApplicationModule(displayName = "merchandising")
package co.distrialdana.merchandising;
