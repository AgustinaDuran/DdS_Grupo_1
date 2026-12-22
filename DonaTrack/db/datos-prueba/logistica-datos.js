// =========================================================================================
// DonaTrack - Datos de prueba de la base documental de Logística (MongoDB)
// =========================================================================================
//
// Colecciones (las crea Spring Data a partir de los @Document del Servicio de Logística):
//   * entregas  -> una por donación asignada; guarda su estado y el historial de cambios embebido
//   * camiones  -> la flota; la ruta activa vive embebida en el camión y referencia sus entregas
//                  por id (@DocumentReference)
//
// Las entregas corresponden a las donaciones segmentadas de db/datos-prueba/estructura-y-datos.sql
// (campo donacionId) y sus estados coinciden con los de esa base, así el polling del Servicio de
// Donaciones no detecta diferencias ni dispara notificaciones al arrancar.
//
// Uso:
//   * Automático: docker-compose.yml lo monta en /docker-entrypoint-initdb.d del contenedor de
//     Mongo, que lo ejecuta sólo cuando el volumen de datos está vacío (primer arranque o
//     después de `docker compose down -v`).
//   * Manual:  docker exec -i donatrack-mongo mongosh < db/datos-prueba/logistica-datos.js
//
// ATENCIÓN: vacía las colecciones antes de cargarlas.
// =========================================================================================

db = db.getSiblingDB("logistica");

db.entregas.deleteMany({});
db.camiones.deleteMany({});

db.entregas.insertMany([
  // donación 2 (Jabón de tocador) -> ENTREGADA
  {
    _id: ObjectId("6a7af2a00000000000000001"),
    donacionId: "2",
    direccionDestino: "Mendoza 2210, Rosario",
    estado: "ENTREGADA",
    ordenVisita: 1,
    fechaHoraEntrega: ISODate("2026-08-13T10:20:00Z"),
    patenteCamion: "AC456EF",
    fechaCreacion: ISODate("2026-08-11T10:00:00Z"),
    historial: [
      { estado: "PENDIENTE", fecha: ISODate("2026-08-11T10:00:00Z") },
      { estado: "EN_TRASLADO", fecha: ISODate("2026-08-13T08:30:00Z") },
      { estado: "ENTREGADA", fecha: ISODate("2026-08-13T10:20:00Z") }
    ],
    _class: "org.donatrack.model.Entrega"
  },
  // donación 3 (Pasta dental) -> ENTREGADA
  {
    _id: ObjectId("6a7af3cc0000000000000002"),
    donacionId: "3",
    direccionDestino: "Mendoza 2210, Rosario",
    estado: "ENTREGADA",
    ordenVisita: 2,
    fechaHoraEntrega: ISODate("2026-08-13T10:40:00Z"),
    patenteCamion: "AC456EF",
    fechaCreacion: ISODate("2026-08-11T10:05:00Z"),
    historial: [
      { estado: "PENDIENTE", fecha: ISODate("2026-08-11T10:05:00Z") },
      { estado: "EN_TRASLADO", fecha: ISODate("2026-08-13T08:30:00Z") },
      { estado: "ENTREGADA", fecha: ISODate("2026-08-13T10:40:00Z") }
    ],
    _class: "org.donatrack.model.Entrega"
  },
  // donación 4 (Fideos secos) -> ENTREGADA
  {
    _id: ObjectId("6aa917200000000000000003"),
    donacionId: "4",
    direccionDestino: "Av. San Martín 450, Lomas de Zamora",
    estado: "ENTREGADA",
    ordenVisita: 1,
    fechaHoraEntrega: ISODate("2026-09-17T11:45:00Z"),
    patenteCamion: "AB123CD",
    fechaCreacion: ISODate("2026-09-15T10:00:00Z"),
    historial: [
      { estado: "PENDIENTE", fecha: ISODate("2026-09-15T10:00:00Z") },
      { estado: "EN_TRASLADO", fecha: ISODate("2026-09-17T08:30:00Z") },
      { estado: "ENTREGADA", fecha: ISODate("2026-09-17T11:45:00Z") }
    ],
    _class: "org.donatrack.model.Entrega"
  },
  // donación 5 (Arroz) -> ENTREGADA
  {
    _id: ObjectId("6aa9184c0000000000000004"),
    donacionId: "5",
    direccionDestino: "Av. San Martín 450, Lomas de Zamora",
    estado: "ENTREGADA",
    ordenVisita: 2,
    fechaHoraEntrega: ISODate("2026-09-17T12:05:00Z"),
    patenteCamion: "AB123CD",
    fechaCreacion: ISODate("2026-09-15T10:05:00Z"),
    historial: [
      { estado: "PENDIENTE", fecha: ISODate("2026-09-15T10:05:00Z") },
      { estado: "EN_TRASLADO", fecha: ISODate("2026-09-17T08:30:00Z") },
      { estado: "ENTREGADA", fecha: ISODate("2026-09-17T12:05:00Z") }
    ],
    _class: "org.donatrack.model.Entrega"
  },
  // donación 8 (Leche larga vida) -> NO_RECIBIDA
  {
    _id: ObjectId("6aeda5200000000000000005"),
    donacionId: "8",
    direccionDestino: "Av. San Martín 450, Lomas de Zamora",
    estado: "NO_RECIBIDA",
    ordenVisita: 1,
    motivoNoRecibida: "No había nadie en el comedor para recibir la entrega",
    patenteCamion: "AB123CD",
    fechaCreacion: ISODate("2026-11-06T10:00:00Z"),
    historial: [
      { estado: "PENDIENTE", fecha: ISODate("2026-11-06T10:00:00Z") },
      { estado: "EN_TRASLADO", fecha: ISODate("2026-11-07T08:30:00Z") },
      { estado: "NO_RECIBIDA", motivo: "No había nadie en el comedor para recibir la entrega", fecha: ISODate("2026-11-07T13:10:00Z") }
    ],
    _class: "org.donatrack.model.Entrega"
  },
  // donación 6 (Camperas de abrigo) -> EN_TRASLADO
  {
    _id: ObjectId("6b13e0a00000000000000006"),
    donacionId: "6",
    direccionDestino: "Ruta Provincial 41 km 12, San Antonio de Areco",
    estado: "EN_TRASLADO",
    ordenVisita: 1,
    patenteCamion: "AD789GH",
    fechaCreacion: ISODate("2026-12-05T10:00:00Z"),
    historial: [
      { estado: "PENDIENTE", fecha: ISODate("2026-12-05T10:00:00Z") },
      { estado: "EN_TRASLADO", fecha: ISODate("2026-12-10T08:30:00Z") }
    ],
    _class: "org.donatrack.model.Entrega"
  },
  // donación 7 (Cuadernos) -> PENDIENTE
  {
    _id: ObjectId("6b13e1cc0000000000000007"),
    donacionId: "7",
    direccionDestino: "Ruta Provincial 41 km 12, San Antonio de Areco",
    estado: "PENDIENTE",
    fechaCreacion: ISODate("2026-12-05T10:05:00Z"),
    historial: [
      { estado: "PENDIENTE", fecha: ISODate("2026-12-05T10:05:00Z") }
    ],
    _class: "org.donatrack.model.Entrega"
  }
]);

db.camiones.insertMany([
  // Camión libre (hizo las entregas de septiembre y noviembre)
  {
    _id: "AB123CD", capacidadVolumen: 20.0, altura: 2.6, capacidadCarga: 3500.0, activo: true,
    latitud: -34.6037, longitud: -58.3816, ultimaActualizacionUbicacion: ISODate("2026-11-07T14:00:00Z"),
    _class: "org.donatrack.model.Camion"
  },
  // Camión libre (hizo las entregas de agosto)
  {
    _id: "AC456EF", capacidadVolumen: 12.0, altura: 2.2, capacidadCarga: 1800.0, activo: true,
    latitud: -34.6158, longitud: -58.4333, ultimaActualizacionUbicacion: ISODate("2026-08-13T11:30:00Z"),
    _class: "org.donatrack.model.Camion"
  },
  // Camión en ruta: lleva las camperas a la Escuela Rural N° 12 (donación 6, EN_TRASLADO)
  {
    _id: "AD789GH", capacidadVolumen: 25.0, altura: 2.8, capacidadCarga: 4500.0, activo: true,
    latitud: -34.4510, longitud: -58.9150, ultimaActualizacionUbicacion: ISODate("2026-12-10T10:15:00Z"),
    rutaActiva: {
      _id: "2f6b8c1e-6d1a-4c8e-9b7a-3e5d2a1f0c9b",
      patenteCamion: "AD789GH",
      // Es un LocalDate: 03:00Z se lee como 9/12 tanto con la JVM en UTC (contenedores) como en
      // hora argentina (servicio corriendo desde el IDE).
      fechaPlanificacion: ISODate("2026-12-09T03:00:00Z"),
      fechaHoraInicio: ISODate("2026-12-10T08:30:00Z"),
      entregas: [ObjectId("6b13e0a00000000000000006")]
    },
    _class: "org.donatrack.model.Camion"
  },
  // Camión dado de baja: no se le asignan rutas
  {
    _id: "AE012IJ", capacidadVolumen: 10.0, altura: 2.0, capacidadCarga: 1200.0, activo: false,
    _class: "org.donatrack.model.Camion"
  }
]);
