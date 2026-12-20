-- =========================================================================================
-- DonaTrack - Script de base de datos: estructura + datos de prueba
-- =========================================================================================
--
-- Crea las tres bases relacionales del sistema y las deja con datos de ejemplo:
--   * donaciones      -> Servicio de Donaciones (catálogo, usuarios, donantes, entidades,
--                        necesidades, bienes, donaciones y su historial de estados)
--   * incentivos      -> Servicio de Incentivos (donaciones registradas, insignias, rankings)
--   * notificaciones  -> Servicio de Notificaciones (registro de notificaciones enviadas)
-- La base documental de Logística (MongoDB) se carga con db/datos-prueba/logistica-datos.js.
--
-- La estructura es la que generan las entidades JPA de cada servicio (mismos nombres de tablas,
-- columnas y claves), así Hibernate (ddl-auto=update) la reconoce y no la modifica.
--
-- Uso:
--   * Automático: docker-compose.yml lo monta en /docker-entrypoint-initdb.d, así que MySQL lo
--     ejecuta la primera vez que se crea el contenedor de la base (después de
--     db/init/esquemas-iniciales.sql, que crea los usuarios de cada servicio).
--   * Manual, sobre un MySQL 8 vacío:   mysql -u root -p < db/datos-prueba/estructura-y-datos.sql
--
-- ATENCIÓN: borra y vuelve a crear las tablas. Correrlo sobre una base con datos los pierde.
--
-- Cada donante y cada entidad queda vinculado (keycloak_user_id) a una cuenta de prueba de Keycloak
-- definida en db/datos-prueba/keycloak/donatrack-users-0.json, que docker-compose.yml importa junto
-- con el realm. Todas usan la contraseña DonaTrack2026 (usuarios: admin, ana.garcia, martin.lopez,
-- supermercadosdelsur, comedor.lospibitos, escuela12, aprenderjuntos).
-- Los correos de prueba usan el dominio reservado example.com, así ningún aviso llega a nadie.
-- =========================================================================================

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

CREATE DATABASE IF NOT EXISTS donaciones;
CREATE DATABASE IF NOT EXISTS incentivos;
CREATE DATABASE IF NOT EXISTS notificaciones;


-- #########################################################################################
-- 1. BASE donaciones - ESTRUCTURA
-- #########################################################################################
USE donaciones;

-- Catálogo de categorías
DROP TABLE IF EXISTS `categorias`;
CREATE TABLE `categorias` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `nombre` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `subcategorias`;
CREATE TABLE `subcategorias` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `nombre` varchar(255) DEFAULT NULL,
  `perecedero` bit(1) DEFAULT NULL,
  `requiere_estado_uso` bit(1) DEFAULT NULL,
  `categoria_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKiucm5ipf0wvec50s8j67r33rk` (`categoria_id`),
  CONSTRAINT `FKiucm5ipf0wvec50s8j67r33rk` FOREIGN KEY (`categoria_id`) REFERENCES `categorias` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Usuarios (herencia JOINED: usuarios -> personas | organizaciones) y sus contactos
DROP TABLE IF EXISTS `usuarios`;
CREATE TABLE `usuarios` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `rol_usuario` enum('ADMINISTRADOR','ORGANIZACION','PERSONA') DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `contactos`;
CREATE TABLE `contactos` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `medio` varchar(255) DEFAULT NULL,
  `valor` varchar(255) DEFAULT NULL,
  `usuario_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKs2956ewen2qc2sqihww7qou5l` (`usuario_id`),
  CONSTRAINT `FKs2956ewen2qc2sqihww7qou5l` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `personas`;
CREATE TABLE `personas` (
  `apellido` varchar(255) DEFAULT NULL,
  `direccion` varchar(255) DEFAULT NULL,
  `edad` int DEFAULT NULL,
  `genero` varchar(255) DEFAULT NULL,
  `nombre` varchar(255) DEFAULT NULL,
  `dni` varchar(255) DEFAULT NULL,
  `tipo_documento` enum('DNI','PASAPORTE') DEFAULT NULL,
  `id` bigint NOT NULL,
  `contacto_predeterminado_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKrx131rboq6y4d3quebi3cb0vd` (`contacto_predeterminado_id`),
  CONSTRAINT `FK5h0v805ecf4uw3md1mrbgt0ks` FOREIGN KEY (`id`) REFERENCES `usuarios` (`id`),
  CONSTRAINT `FKrx131rboq6y4d3quebi3cb0vd` FOREIGN KEY (`contacto_predeterminado_id`) REFERENCES `contactos` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `organizaciones`;
CREATE TABLE `organizaciones` (
  `cuit` varchar(255) DEFAULT NULL,
  `razon_social` varchar(255) DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FK17cofn8esdxv9u3x9ms3m4s7r` FOREIGN KEY (`id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `organizacion_representantes`;
CREATE TABLE `organizacion_representantes` (
  `organizacion_id` bigint NOT NULL,
  `persona_id` bigint NOT NULL,
  KEY `FK4ij9rcd1oysxewesltkmkfvcq` (`persona_id`),
  KEY `FKoq70ddya483btl00ysp3usnjs` (`organizacion_id`),
  CONSTRAINT `FK4ij9rcd1oysxewesltkmkfvcq` FOREIGN KEY (`persona_id`) REFERENCES `personas` (`id`),
  CONSTRAINT `FKoq70ddya483btl00ysp3usnjs` FOREIGN KEY (`organizacion_id`) REFERENCES `organizaciones` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `organizacion_roles`;
CREATE TABLE `organizacion_roles` (
  `organizacion_id` bigint NOT NULL,
  `roles_organizacion` enum('DONANTE','ENTIDAD_BENEFICIARIA') DEFAULT NULL,
  KEY `FKh21lsy8nweuhsb9nawcqsq54g` (`organizacion_id`),
  CONSTRAINT `FKh21lsy8nweuhsb9nawcqsq54g` FOREIGN KEY (`organizacion_id`) REFERENCES `organizaciones` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Donantes (herencia JOINED: donantes -> donantes_persona | donantes_juridicos)
DROP TABLE IF EXISTS `donantes`;
CREATE TABLE `donantes` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `keycloak_user_id` varchar(255) DEFAULT NULL,
  `usuario_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKpnmvn6c26cef4qn62twfyj3n2` (`keycloak_user_id`),
  UNIQUE KEY `UKs2h57itv1vjefep4oowfq98l3` (`usuario_id`),
  CONSTRAINT `FKgsoa0bvcjq3m96eyaq1uuhwj9` FOREIGN KEY (`usuario_id`) REFERENCES `usuarios` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donantes_persona`;
CREATE TABLE `donantes_persona` (
  `estado_actividad` enum('ACTIVO','INACTIVO') DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FK3myq3jqkxyemwc6vhgwnx46i2` FOREIGN KEY (`id`) REFERENCES `donantes` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donantes_juridicos`;
CREATE TABLE `donantes_juridicos` (
  `rubro` varchar(255) DEFAULT NULL,
  `tipo_persona_juridica` enum('EMPRESA','GUBERNAMENTAL','INSTITUCION','ONG') DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKee4typl2463sig0i9g43e15k` FOREIGN KEY (`id`) REFERENCES `donantes` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Entidades beneficiarias y sus necesidades (herencia JOINED: necesidades -> recurrentes | extraordinarias)
DROP TABLE IF EXISTS `entidades_beneficiarias`;
CREATE TABLE `entidades_beneficiarias` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `direccion` varchar(255) DEFAULT NULL,
  `keycloak_user_id` varchar(255) DEFAULT NULL,
  `tipo_entidad` enum('COMEDOR','ESCUELARURAL','ESPACIOTUTORIA') DEFAULT NULL,
  `organizacion_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKowcggf1n5okehi6it6yo1odfu` (`keycloak_user_id`),
  UNIQUE KEY `UKmx4lkhv8x4alqhrnagyvbqsxp` (`organizacion_id`),
  CONSTRAINT `FK4jq52bb47wgl5qgqmhvy2j6r9` FOREIGN KEY (`organizacion_id`) REFERENCES `organizaciones` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `necesidades`;
CREATE TABLE `necesidades` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `activa` bit(1) DEFAULT NULL,
  `cantidad` int DEFAULT NULL,
  `cantidad_satisfecha` int DEFAULT 0,
  `descripcion` varchar(255) DEFAULT NULL,
  `entidad_id` bigint DEFAULT NULL,
  `subcategoria_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKleduymlad9u0nih9ilfm9ro6l` (`entidad_id`),
  KEY `FKao8ureaaw79mqo038pdut4u5a` (`subcategoria_id`),
  CONSTRAINT `FKao8ureaaw79mqo038pdut4u5a` FOREIGN KEY (`subcategoria_id`) REFERENCES `subcategorias` (`id`),
  CONSTRAINT `FKleduymlad9u0nih9ilfm9ro6l` FOREIGN KEY (`entidad_id`) REFERENCES `entidades_beneficiarias` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `necesidades_recurrentes`;
CREATE TABLE `necesidades_recurrentes` (
  `frecuencia` int DEFAULT NULL,
  `fecha_proxima_reactivacion` date DEFAULT NULL,
  `tipo_periodo` enum('ANIO','DIA','MES','SEMANA') DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FK1g8jh8m4uhq7b3smaw7s32x87` FOREIGN KEY (`id`) REFERENCES `necesidades` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `necesidades_extraordinarias`;
CREATE TABLE `necesidades_extraordinarias` (
  `motivo` varchar(255) DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKouumv2xeaa5h2p2q67kbmbmp7` FOREIGN KEY (`id`) REFERENCES `necesidades` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Bienes (herencia JOINED: bienes -> bienes_estado | bienes_medibles -> bienes_medibles_perecederos)
DROP TABLE IF EXISTS `bienes`;
CREATE TABLE `bienes` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `descripcion` varchar(255) DEFAULT NULL,
  `foto` varchar(255) DEFAULT NULL,
  `nombre` varchar(255) DEFAULT NULL,
  `subcategoria_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FK8tawjmotyuui8oxkx5fwm6na1` (`subcategoria_id`),
  CONSTRAINT `FK8tawjmotyuui8oxkx5fwm6na1` FOREIGN KEY (`subcategoria_id`) REFERENCES `subcategorias` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `bienes_estado`;
CREATE TABLE `bienes_estado` (
  `estado_uso` bit(1) DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FK5432kwyclw3gaa7mxkedbjyl2` FOREIGN KEY (`id`) REFERENCES `bienes` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `bienes_medibles`;
CREATE TABLE `bienes_medibles` (
  `cantidad_bien` float DEFAULT NULL,
  `unidad` enum('GRAMO','KILOGRAMO','LITRO','UNIDAD') DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKqdres6x6uxf95prbofrjolp5v` FOREIGN KEY (`id`) REFERENCES `bienes` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `bienes_medibles_perecederos`;
CREATE TABLE `bienes_medibles_perecederos` (
  `fecha_vencimiento` date DEFAULT NULL,
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKbota7dfvy4svyh1icbfewfead` FOREIGN KEY (`id`) REFERENCES `bienes_medibles` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Donaciones: la completa y las segmentadas por subcategoría, vencimiento y estado de uso
DROP TABLE IF EXISTS `donaciones_completas`;
CREATE TABLE `donaciones_completas` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `descripcion` varchar(255) DEFAULT NULL,
  `fecha_ingreso` datetime(6) DEFAULT NULL,
  `donante_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKlputchcey1tr1qt53aqtxtwhq` (`donante_id`),
  CONSTRAINT `FKlputchcey1tr1qt53aqtxtwhq` FOREIGN KEY (`donante_id`) REFERENCES `donantes` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donacion_completa_items`;
CREATE TABLE `donacion_completa_items` (
  `donacion_completa_id` bigint NOT NULL,
  `bien_id` bigint DEFAULT NULL,
  `cantidad` int DEFAULT NULL,
  KEY `FK6yj789kmsey5trb4eeuqmkap7` (`bien_id`),
  KEY `FKtj6xw5xgnpc1fgjgpmcqi9yab` (`donacion_completa_id`),
  CONSTRAINT `FK6yj789kmsey5trb4eeuqmkap7` FOREIGN KEY (`bien_id`) REFERENCES `bienes` (`id`),
  CONSTRAINT `FKtj6xw5xgnpc1fgjgpmcqi9yab` FOREIGN KEY (`donacion_completa_id`) REFERENCES `donaciones_completas` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donaciones_segmentadas`;
CREATE TABLE `donaciones_segmentadas` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `descripcion` varchar(255) DEFAULT NULL,
  `fecha_ingreso` datetime(6) DEFAULT NULL,
  `foto_entrega` varchar(255) DEFAULT NULL,
  `version` bigint DEFAULT NULL,
  `donante_id` bigint DEFAULT NULL,
  `entidad_beneficiaria_id` bigint DEFAULT NULL,
  `estado_actual_id` bigint DEFAULT NULL,
  `subcategoria_id` bigint DEFAULT NULL,
  -- Código público de seguimiento. Las filas de prueba lo reciben al arrancar servicio-donaciones
  -- (CodigoSeguimientoInicializador).
  `codigo_seguimiento` varchar(12) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK_donaciones_codigo_seguimiento` (`codigo_seguimiento`),
  KEY `FKsoi34j01o1n26h170aman4wb5` (`donante_id`),
  KEY `FK3o3ugxboom26fr7yyllkstm8a` (`entidad_beneficiaria_id`),
  KEY `FKqmfr95i4hdg0iy0nus1ya6qvg` (`estado_actual_id`),
  KEY `FKlspr3iv2123a1nyq05vxf346t` (`subcategoria_id`),
  CONSTRAINT `FK3o3ugxboom26fr7yyllkstm8a` FOREIGN KEY (`entidad_beneficiaria_id`) REFERENCES `entidades_beneficiarias` (`id`),
  CONSTRAINT `FKlspr3iv2123a1nyq05vxf346t` FOREIGN KEY (`subcategoria_id`) REFERENCES `subcategorias` (`id`),
  CONSTRAINT `FKqmfr95i4hdg0iy0nus1ya6qvg` FOREIGN KEY (`estado_actual_id`) REFERENCES `estados_donacion` (`id`),
  CONSTRAINT `FKsoi34j01o1n26h170aman4wb5` FOREIGN KEY (`donante_id`) REFERENCES `donantes` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donacion_items`;
CREATE TABLE `donacion_items` (
  `donacion_id` bigint NOT NULL,
  `bien_id` bigint DEFAULT NULL,
  `cantidad` int DEFAULT NULL,
  KEY `FKphee09g4bhnino3ujf8dgau7x` (`bien_id`),
  KEY `FKk11a2rf4vwuvydxleyvuflsmv` (`donacion_id`),
  CONSTRAINT `FKk11a2rf4vwuvydxleyvuflsmv` FOREIGN KEY (`donacion_id`) REFERENCES `donaciones_segmentadas` (`id`),
  CONSTRAINT `FKphee09g4bhnino3ujf8dgau7x` FOREIGN KEY (`bien_id`) REFERENCES `bienes` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Estados de donación (patrón State, herencia JOINED) e historial
DROP TABLE IF EXISTS `estados_donacion`;
CREATE TABLE `estados_donacion` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `estado` enum('ASIGNACION_REALIZADA','ENTREGADA','ENTREGA_FALLIDA','EN_DEPOSITO','EN_TRASLADO','LISTA_PARA_ENTREGAR','VENCIDA') DEFAULT NULL,
  `fecha_ingreso_estado` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `estados_en_deposito`;
CREATE TABLE `estados_en_deposito` (
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKgths9ae9s9tyv5ib1qoq7tstl` FOREIGN KEY (`id`) REFERENCES `estados_donacion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `estados_asignacion_realizada`;
CREATE TABLE `estados_asignacion_realizada` (
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKf53d0gte6b2s2np47i2d7wq2i` FOREIGN KEY (`id`) REFERENCES `estados_donacion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `estados_lista_para_entregar`;
CREATE TABLE `estados_lista_para_entregar` (
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKc2cfdt1mhsg32rydbtd1r8pae` FOREIGN KEY (`id`) REFERENCES `estados_donacion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `estados_en_traslado`;
CREATE TABLE `estados_en_traslado` (
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FKjhxyk9p47r15kwu9letkvxolp` FOREIGN KEY (`id`) REFERENCES `estados_donacion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `estados_entregada`;
CREATE TABLE `estados_entregada` (
  `id` bigint NOT NULL,
  `entidad_beneficiaria_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FK2ohru4dywwh8hxgx8djwu8udn` (`entidad_beneficiaria_id`),
  CONSTRAINT `FK2ohru4dywwh8hxgx8djwu8udn` FOREIGN KEY (`entidad_beneficiaria_id`) REFERENCES `entidades_beneficiarias` (`id`),
  CONSTRAINT `FKdfhiq74i6l3spg4ef4996tcep` FOREIGN KEY (`id`) REFERENCES `estados_donacion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `estados_entrega_fallida`;
CREATE TABLE `estados_entrega_fallida` (
  `justificacion` varchar(255) DEFAULT NULL,
  `id` bigint NOT NULL,
  `entidad_beneficiaria_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKsu6wuy1ga0fft90ynk6v67nty` (`entidad_beneficiaria_id`),
  CONSTRAINT `FKhiasib4r9ub6r5lvo27xmqssq` FOREIGN KEY (`id`) REFERENCES `estados_donacion` (`id`),
  CONSTRAINT `FKsu6wuy1ga0fft90ynk6v67nty` FOREIGN KEY (`entidad_beneficiaria_id`) REFERENCES `entidades_beneficiarias` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `estados_vencido`;
CREATE TABLE `estados_vencido` (
  `id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `FK1pb98buk5dajw4npln6vsisnh` FOREIGN KEY (`id`) REFERENCES `estados_donacion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donacion_historial_estados`;
CREATE TABLE `donacion_historial_estados` (
  `donacion_id` bigint NOT NULL,
  `estado_id` bigint NOT NULL,
  UNIQUE KEY `UK1ba7kuroxgociyjla8w49hkgp` (`estado_id`),
  KEY `FKje7th5lwnwgx979l34lsoosww` (`donacion_id`),
  CONSTRAINT `FK4xqrr8i1fpfs9myx8lkr2kiis` FOREIGN KEY (`estado_id`) REFERENCES `estados_donacion` (`id`),
  CONSTRAINT `FKje7th5lwnwgx979l34lsoosww` FOREIGN KEY (`donacion_id`) REFERENCES `donaciones_segmentadas` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Resultado del job de asignación (rankings de entidades por algoritmo)
DROP TABLE IF EXISTS `resultados_asignacion`;
CREATE TABLE `resultados_asignacion` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `fecha_calculo` datetime(6) NOT NULL,
  `tiene_coincidencias` bit(1) NOT NULL,
  `donacion_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKe0f1kd5rixks4p6cx424nnupe` (`donacion_id`),
  CONSTRAINT `FK5juskwd43xcwa7qg4h6ogdtw3` FOREIGN KEY (`donacion_id`) REFERENCES `donaciones_segmentadas` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `items_ranking_asignacion`;
CREATE TABLE `items_ranking_asignacion` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `lista` varchar(50) NOT NULL,
  `posicion` int NOT NULL,
  `entidad_id` bigint NOT NULL,
  `resultado_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKfl1n9i70vijjwnnqmqk86p8ao` (`entidad_id`),
  KEY `FKh3iorlt5481whwrseqfw59kpu` (`resultado_id`),
  CONSTRAINT `FKfl1n9i70vijjwnnqmqk86p8ao` FOREIGN KEY (`entidad_id`) REFERENCES `entidades_beneficiarias` (`id`),
  CONSTRAINT `FKh3iorlt5481whwrseqfw59kpu` FOREIGN KEY (`resultado_id`) REFERENCES `resultados_asignacion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `logistica_registros_pendientes`;
CREATE TABLE `logistica_registros_pendientes` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `creado_en` datetime(6) NOT NULL,
  `intentos` int NOT NULL,
  `proximo_intento` datetime(6) NOT NULL,
  `solicitud_json` longtext NOT NULL,
  PRIMARY KEY (`id`),
  KEY `IDX_logistica_registros_proximo_intento` (`proximo_intento`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;


-- #########################################################################################
-- 2. BASE donaciones - DATOS DE PRUEBA
-- #########################################################################################

-- Catálogo
INSERT INTO `categorias` (id, nombre) VALUES
  (1, 'Alimentos'),
  (2, 'Conservas'),
  (3, 'Vestimenta'),
  (4, 'Útiles escolares'),
  (5, 'Higiene personal');
INSERT INTO `subcategorias` (id, nombre, perecedero, requiere_estado_uso, categoria_id) VALUES
  (1, 'Fideos secos', FALSE, FALSE, 1),
  (2, 'Arroz', FALSE, FALSE, 1),
  (3, 'Leche larga vida', TRUE, FALSE, 1),
  (4, 'Atún en lata', TRUE, FALSE, 2),
  (5, 'Camperas de abrigo', FALSE, TRUE, 3),
  (6, 'Calzado', FALSE, TRUE, 3),
  (7, 'Cuadernos', FALSE, FALSE, 4),
  (8, 'Lápices y colores', FALSE, FALSE, 4),
  (9, 'Jabón de tocador', FALSE, FALSE, 5),
  (10, 'Pasta dental', FALSE, FALSE, 5);

-- Usuarios: 1-5 personas (2 donantes y 3 representantes de organizaciones), 6-9 organizaciones
INSERT INTO `usuarios` (id, rol_usuario) VALUES
  (1, 'PERSONA'),
  (2, 'PERSONA'),
  (3, 'PERSONA'),
  (4, 'PERSONA'),
  (5, 'PERSONA'),
  (6, 'ORGANIZACION'),
  (7, 'ORGANIZACION'),
  (8, 'ORGANIZACION'),
  (9, 'ORGANIZACION');
INSERT INTO `contactos` (id, medio, valor, usuario_id) VALUES
  (1, 'MAIL', 'ana.garcia@example.com', 1),
  (2, 'WHATSAPP', '+5491155550101', 1),
  (3, 'MAIL', 'martin.lopez@example.com', 2),
  (4, 'MAIL', 'lucia.fernandez@example.com', 3),
  (5, 'MAIL', 'jorge.ramirez@example.com', 4),
  (6, 'MAIL', 'carla.mendez@example.com', 5),
  (7, 'MAIL', 'donaciones@supermercadosdelsur.example.com', 6),
  (8, 'MAIL', 'comedor.lospibitos@example.com', 7),
  (9, 'MAIL', 'escuela12.marianomoreno@example.com', 8),
  (10, 'MAIL', 'contacto@aprenderjuntos.example.com', 9);
INSERT INTO `personas` (id, nombre, apellido, edad, tipo_documento, dni, genero, direccion, contacto_predeterminado_id) VALUES
  (1, 'Ana', 'García', 34, 'DNI', '30123456', 'Femenino', 'Av. Rivadavia 4321, CABA', 1),
  (2, 'Martín', 'López', 41, 'DNI', '25987654', 'Masculino', 'Calle 7 N° 845, La Plata', 3),
  (3, 'Lucía', 'Fernández', 38, 'DNI', '28456789', 'Femenino', 'Av. Mitre 1500, Avellaneda', 4),
  (4, 'Jorge', 'Ramírez', 52, 'DNI', '20345678', 'Masculino', 'Av. San Martín 450, Lomas de Zamora', 5),
  (5, 'Carla', 'Méndez', 45, 'DNI', '23456789', 'Femenino', 'Ruta Provincial 41 km 12, San Antonio de Areco', 6);
INSERT INTO `organizaciones` (id, razon_social, cuit) VALUES
  (6, 'Supermercados del Sur S.A.', '30-71234567-9'),
  (7, 'Comedor Los Pibitos', '30-70111222-3'),
  (8, 'Escuela Rural N° 12 Mariano Moreno', '30-68555444-1'),
  (9, 'Asociación Civil Aprender Juntos', '30-71999888-5');
INSERT INTO `organizacion_roles` (organizacion_id, roles_organizacion) VALUES
  (6, 'DONANTE'),
  (7, 'ENTIDAD_BENEFICIARIA'),
  (8, 'ENTIDAD_BENEFICIARIA'),
  (9, 'ENTIDAD_BENEFICIARIA');
INSERT INTO `organizacion_representantes` (organizacion_id, persona_id) VALUES
  (6, 3),
  (7, 4),
  (8, 5),
  (9, 4);

-- Donantes: Ana García y Martín López (personas) y Supermercados del Sur S.A. (jurídico).
-- keycloak_user_id es el id de su cuenta de prueba en db/datos-prueba/keycloak/donatrack-users-0.json.
INSERT INTO `donantes` (id, keycloak_user_id, usuario_id) VALUES
  (1, '5d1f0c2a-1b3e-4c5d-8e6f-000000000101', 1),
  (2, '5d1f0c2a-1b3e-4c5d-8e6f-000000000102', 2),
  (3, '5d1f0c2a-1b3e-4c5d-8e6f-000000000103', 6);
INSERT INTO `donantes_persona` (id, estado_actividad) VALUES
  (1, 'ACTIVO'),
  (2, 'ACTIVO');
INSERT INTO `donantes_juridicos` (id, tipo_persona_juridica, rubro) VALUES
  (3, 'EMPRESA', 'Supermercados');

-- Entidades beneficiarias (keycloak_user_id: su cuenta de prueba, igual que los donantes)
INSERT INTO `entidades_beneficiarias` (id, tipo_entidad, direccion, keycloak_user_id, organizacion_id) VALUES
  (1, 'COMEDOR', 'Av. San Martín 450, Lomas de Zamora', '5d1f0c2a-1b3e-4c5d-8e6f-000000000201', 7),
  (2, 'ESCUELARURAL', 'Ruta Provincial 41 km 12, San Antonio de Areco', '5d1f0c2a-1b3e-4c5d-8e6f-000000000202', 8),
  (3, 'ESPACIOTUTORIA', 'Mendoza 2210, Rosario', '5d1f0c2a-1b3e-4c5d-8e6f-000000000203', 9);
INSERT INTO `necesidades` (id, entidad_id, subcategoria_id, descripcion, cantidad, activa) VALUES
  (1, 1, 1, 'Fideos para el almuerzo diario', 60, TRUE),
  (2, 1, 2, 'Arroz para el almuerzo diario', 40, TRUE),
  (3, 1, 3, 'Leche para la merienda', 40, TRUE),
  (4, 2, 5, 'Camperas para alumnos que viajan desde zonas rurales', 25, TRUE),
  (5, 2, 7, 'Cuadernos para el inicio del ciclo lectivo 2027', 50, TRUE),
  (6, 3, 8, 'Útiles para el taller de apoyo escolar', 20, TRUE),
  (7, 3, 9, 'Kits de higiene para las familias del barrio', 30, FALSE);
INSERT INTO `necesidades_recurrentes` (id, tipo_periodo, frecuencia) VALUES
  (1, 'SEMANA', 1),
  (2, 'SEMANA', 1),
  (3, 'SEMANA', 1),
  (6, 'MES', 1);
INSERT INTO `necesidades_extraordinarias` (id, motivo) VALUES
  (4, 'Temporada invernal'),
  (5, 'Inicio de clases'),
  (7, 'Campaña de higiene 2026 (saldada)');

-- Bienes donados
INSERT INTO `bienes` (id, nombre, descripcion, foto, subcategoria_id) VALUES
  (1, 'Atún en lata 170 g', 'Atún al natural', NULL, 4),
  (2, 'Jabón de tocador 90 g', 'Jabón neutro', NULL, 9),
  (3, 'Pasta dental 90 g', 'Pasta dental con flúor', NULL, 10),
  (4, 'Fideos secos 500 g', 'Fideos tipo tirabuzón', NULL, 1),
  (5, 'Arroz largo fino 1 kg', 'Arroz blanco', NULL, 2),
  (6, 'Campera de abrigo talle M', 'Campera inflable, en buen estado', NULL, 5),
  (7, 'Cuaderno tapa dura 48 hojas', 'Cuaderno rayado', NULL, 7),
  (8, 'Leche larga vida 1 L', 'Leche entera UAT', NULL, 3),
  (9, 'Caja de lápices de colores x12', 'Lápices de colores largos', NULL, 8),
  (10, 'Zapatillas talle 38', 'Zapatillas deportivas sin uso', NULL, 6);
INSERT INTO `bienes_medibles` (id, unidad, cantidad_bien) VALUES
  (1, 'UNIDAD', 1.0),
  (2, 'UNIDAD', 1.0),
  (3, 'UNIDAD', 1.0),
  (4, 'GRAMO', 500.0),
  (5, 'KILOGRAMO', 1.0),
  (7, 'UNIDAD', 1.0),
  (8, 'LITRO', 1.0),
  (9, 'UNIDAD', 1.0);
INSERT INTO `bienes_medibles_perecederos` (id, fecha_vencimiento) VALUES
  (1, '2026-11-30'),
  (8, '2027-03-15');
-- estado_uso: TRUE = usado, FALSE = nuevo
INSERT INTO `bienes_estado` (id, estado_uso) VALUES
  (6, TRUE),
  (10, FALSE);

-- Donaciones tal como las cargó cada donante
INSERT INTO `donaciones_completas` (id, donante_id, fecha_ingreso, descripcion) VALUES
  (1, 3, '2026-07-01 12:00:00', 'Conservas de atún'),
  (2, 3, '2026-08-10 08:00:00', 'Artículos de higiene'),
  (3, 1, '2026-09-14 10:30:00', 'Alimentos secos para comedores'),
  (4, 1, '2026-10-20 16:00:00', 'Abrigo y útiles escolares'),
  (5, 2, '2026-11-05 09:40:00', 'Leche para la merienda'),
  (6, 1, '2026-11-25 11:15:00', 'Lápices para el espacio de tutorías'),
  (7, 2, '2026-12-02 18:20:00', 'Zapatillas');
INSERT INTO `donacion_completa_items` (donacion_completa_id, bien_id, cantidad) VALUES
  (1, 1, 20),
  (2, 2, 30),
  (2, 3, 30),
  (3, 4, 6),
  (3, 5, 5),
  (4, 6, 2),
  (4, 7, 10),
  (5, 8, 12),
  (6, 9, 8),
  (7, 10, 3);

-- Donaciones segmentadas (una por combinación de subcategoría, vencimiento y estado de uso). Estado actual de cada una:
--   1 atún           VENCIDA               (venció en depósito sin entidad que la necesite)
--   2 jabón          ENTREGADA             -> Asociación Civil Aprender Juntos
--   3 pasta dental   ENTREGADA             -> Asociación Civil Aprender Juntos
--   4 fideos         ENTREGADA             -> Comedor Los Pibitos
--   5 arroz          ENTREGADA             -> Comedor Los Pibitos
--   6 camperas       EN_TRASLADO           -> Escuela Rural N° 12 (camión AD789GH en ruta)
--   7 cuadernos      LISTA_PARA_ENTREGAR   -> Escuela Rural N° 12
--   8 leche          ENTREGA_FALLIDA       -> Comedor Los Pibitos
--   9 lápices        EN_DEPOSITO           (con ranking de asignación ya calculado)
--  10 zapatillas     EN_DEPOSITO           (el job de asignación todavía no la procesó)
INSERT INTO `estados_donacion` (id, estado, fecha_ingreso_estado) VALUES
  (1, 'EN_DEPOSITO', '2026-07-01 12:00:00'),
  (2, 'EN_DEPOSITO', '2026-08-10 08:00:00'),
  (3, 'EN_DEPOSITO', '2026-08-10 08:00:00'),
  (4, 'ASIGNACION_REALIZADA', '2026-08-11 10:00:00'),
  (5, 'ASIGNACION_REALIZADA', '2026-08-11 10:05:00'),
  (6, 'LISTA_PARA_ENTREGAR', '2026-08-12 09:00:00'),
  (7, 'LISTA_PARA_ENTREGAR', '2026-08-12 09:05:00'),
  (8, 'EN_TRASLADO', '2026-08-13 08:30:00'),
  (9, 'EN_TRASLADO', '2026-08-13 08:30:00'),
  (10, 'ENTREGADA', '2026-08-13 10:20:00'),
  (11, 'ENTREGADA', '2026-08-13 10:40:00'),
  (12, 'EN_DEPOSITO', '2026-09-14 10:30:00'),
  (13, 'EN_DEPOSITO', '2026-09-14 10:30:00'),
  (14, 'ASIGNACION_REALIZADA', '2026-09-15 10:00:00'),
  (15, 'ASIGNACION_REALIZADA', '2026-09-15 10:05:00'),
  (16, 'LISTA_PARA_ENTREGAR', '2026-09-16 09:00:00'),
  (17, 'LISTA_PARA_ENTREGAR', '2026-09-16 09:05:00'),
  (18, 'EN_TRASLADO', '2026-09-17 08:30:00'),
  (19, 'EN_TRASLADO', '2026-09-17 08:30:00'),
  (20, 'ENTREGADA', '2026-09-17 11:45:00'),
  (21, 'ENTREGADA', '2026-09-17 12:05:00'),
  (22, 'EN_DEPOSITO', '2026-10-20 16:00:00'),
  (23, 'EN_DEPOSITO', '2026-10-20 16:00:00'),
  (24, 'EN_DEPOSITO', '2026-11-05 09:40:00'),
  (25, 'ASIGNACION_REALIZADA', '2026-11-06 10:00:00'),
  (26, 'LISTA_PARA_ENTREGAR', '2026-11-06 15:00:00'),
  (27, 'EN_TRASLADO', '2026-11-07 08:30:00'),
  (28, 'ENTREGA_FALLIDA', '2026-11-07 13:10:00'),
  (29, 'EN_DEPOSITO', '2026-11-25 11:15:00'),
  (30, 'VENCIDA', '2026-12-01 03:00:00'),
  (31, 'EN_DEPOSITO', '2026-12-02 18:20:00'),
  (32, 'ASIGNACION_REALIZADA', '2026-12-05 10:00:00'),
  (33, 'ASIGNACION_REALIZADA', '2026-12-05 10:05:00'),
  (34, 'LISTA_PARA_ENTREGAR', '2026-12-08 09:00:00'),
  (35, 'LISTA_PARA_ENTREGAR', '2026-12-09 09:00:00'),
  (36, 'EN_TRASLADO', '2026-12-10 08:30:00');
INSERT INTO `estados_en_deposito` (id) VALUES
  (1),
  (2),
  (3),
  (12),
  (13),
  (22),
  (23),
  (24),
  (29),
  (31);
INSERT INTO `estados_asignacion_realizada` (id) VALUES
  (4),
  (5),
  (14),
  (15),
  (25),
  (32),
  (33);
INSERT INTO `estados_lista_para_entregar` (id) VALUES
  (6),
  (7),
  (16),
  (17),
  (26),
  (34),
  (35);
INSERT INTO `estados_en_traslado` (id) VALUES
  (8),
  (9),
  (18),
  (19),
  (27),
  (36);
INSERT INTO `estados_entregada` (id, entidad_beneficiaria_id) VALUES
  (10, 3),
  (11, 3),
  (20, 1),
  (21, 1);
INSERT INTO `estados_entrega_fallida` (id, justificacion, entidad_beneficiaria_id) VALUES
  (28, 'No había nadie en el comedor para recibir la entrega', 1);
INSERT INTO `estados_vencido` (id) VALUES
  (30);
INSERT INTO `donaciones_segmentadas` (id, donante_id, subcategoria_id, entidad_beneficiaria_id, estado_actual_id, fecha_ingreso, descripcion, foto_entrega, version) VALUES
  (1, 3, 4, NULL, 30, '2026-07-01 12:00:00', NULL, NULL, 1),
  (2, 3, 9, 3, 10, '2026-08-10 08:00:00', NULL, NULL, 4),
  (3, 3, 10, 3, 11, '2026-08-10 08:00:00', NULL, NULL, 4),
  (4, 1, 1, 1, 20, '2026-09-14 10:30:00', NULL, NULL, 4),
  (5, 1, 2, 1, 21, '2026-09-14 10:30:00', NULL, NULL, 4),
  (6, 1, 5, 2, 36, '2026-10-20 16:00:00', NULL, NULL, 3),
  (7, 1, 7, 2, 35, '2026-10-20 16:00:00', NULL, NULL, 2),
  (8, 2, 3, 1, 28, '2026-11-05 09:40:00', NULL, NULL, 4),
  (9, 1, 8, NULL, 29, '2026-11-25 11:15:00', NULL, NULL, 0),
  (10, 2, 6, NULL, 31, '2026-12-02 18:20:00', NULL, NULL, 0);
INSERT INTO `donacion_items` (donacion_id, bien_id, cantidad) VALUES
  (1, 1, 20),
  (2, 2, 30),
  (3, 3, 30),
  (4, 4, 6),
  (5, 5, 5),
  (6, 6, 2),
  (7, 7, 10),
  (8, 8, 12),
  (9, 9, 8),
  (10, 10, 3);
-- Historial: todos los estados por los que pasó cada donación, en orden
INSERT INTO `donacion_historial_estados` (donacion_id, estado_id) VALUES
  (1, 1),
  (1, 30),
  (2, 2),
  (2, 4),
  (2, 6),
  (2, 8),
  (2, 10),
  (3, 3),
  (3, 5),
  (3, 7),
  (3, 9),
  (3, 11),
  (4, 12),
  (4, 14),
  (4, 16),
  (4, 18),
  (4, 20),
  (5, 13),
  (5, 15),
  (5, 17),
  (5, 19),
  (5, 21),
  (6, 22),
  (6, 32),
  (6, 34),
  (6, 36),
  (7, 23),
  (7, 33),
  (7, 35),
  (8, 24),
  (8, 25),
  (8, 26),
  (8, 27),
  (8, 28),
  (9, 29),
  (10, 31);

-- Ranking calculado por el job de asignación para la donación de lápices
INSERT INTO `resultados_asignacion` (id, donacion_id, tiene_coincidencias, fecha_calculo) VALUES
  (1, 9, TRUE, '2026-11-26 03:00:00');
INSERT INTO `items_ranking_asignacion` (id, resultado_id, lista, posicion, entidad_id) VALUES
  (1, 1, 'COINCIDENCIAS', 1, 3),
  (2, 1, 'COMPATIBILIDAD_SEMANTICA', 1, 3),
  (3, 1, 'PRIORIDAD_SUBATENDIDOS', 1, 2),
  (4, 1, 'PRIORIDAD_SUBATENDIDOS', 2, 3),
  (5, 1, 'PRIORIDAD_SUBATENDIDOS', 3, 1);


-- #########################################################################################
-- 3. BASE incentivos - ESTRUCTURA
-- #########################################################################################
USE incentivos;

-- Insignias que otorgan las misiones
DROP TABLE IF EXISTS `insignias`;
CREATE TABLE `insignias` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `imagen` varchar(255) DEFAULT NULL,
  `nivel` enum('BRONCE','ORO','PLATA') DEFAULT NULL,
  `nombre` varchar(255) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKqblcv210p6bvsv6umdp8a8v2d` (`nombre`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Donantes (clave: id de Donaciones; nombre visible separado) y las donaciones que registraron
DROP TABLE IF EXISTS `donantes_incentivos`;
CREATE TABLE `donantes_incentivos` (
  `nombre_usuario` varchar(255) NOT NULL,
  `impacto_acumulado` int DEFAULT NULL,
  `nombre_categoria_actual` varchar(255) DEFAULT NULL,
  `nombre_visible` varchar(255) DEFAULT NULL,
  `total_donaciones` int DEFAULT NULL,
  PRIMARY KEY (`nombre_usuario`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donantes_incentivos_insignias_ganadas`;
CREATE TABLE `donantes_incentivos_insignias_ganadas` (
  `donante_incentivos_nombre_usuario` varchar(255) NOT NULL,
  `insignias_ganadas_id` bigint NOT NULL,
  KEY `FKifpv8ul27ferx00uocwj601h9` (`insignias_ganadas_id`),
  KEY `FKivpbld34u1spl4sbehe1i3fig` (`donante_incentivos_nombre_usuario`),
  CONSTRAINT `FKifpv8ul27ferx00uocwj601h9` FOREIGN KEY (`insignias_ganadas_id`) REFERENCES `insignias` (`id`),
  CONSTRAINT `FKivpbld34u1spl4sbehe1i3fig` FOREIGN KEY (`donante_incentivos_nombre_usuario`) REFERENCES `donantes_incentivos` (`nombre_usuario`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donaciones_registradas`;
CREATE TABLE `donaciones_registradas` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `cantidad_bienes` int DEFAULT NULL,
  `fecha_ingreso` date DEFAULT NULL,
  `nombre_usuario` varchar(255) DEFAULT NULL,
  `organizacion` varchar(255) DEFAULT NULL,
  `periodo` varchar(255) DEFAULT NULL,
  `subcategoria` varchar(255) DEFAULT NULL,
  `donante_id` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKehpkg5peoskbiqp81oyfb51c0` (`donante_id`),
  CONSTRAINT `FKehpkg5peoskbiqp81oyfb51c0` FOREIGN KEY (`donante_id`) REFERENCES `donantes_incentivos` (`nombre_usuario`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `donacion_registrada_bienes`;
CREATE TABLE `donacion_registrada_bienes` (
  `donacion_id` bigint NOT NULL,
  `bien` varchar(255) DEFAULT NULL,
  KEY `FK5togfc6qwmpthh4eat9jy2frd` (`donacion_id`),
  CONSTRAINT `FK5togfc6qwmpthh4eat9jy2frd` FOREIGN KEY (`donacion_id`) REFERENCES `donaciones_registradas` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Ranking mensual (podio de los 3 donantes con más misiones cumplidas en el mes)
DROP TABLE IF EXISTS `rankings_mensuales`;
CREATE TABLE `rankings_mensuales` (
  `id_periodo` varchar(255) NOT NULL,
  PRIMARY KEY (`id_periodo`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
DROP TABLE IF EXISTS `puestos_ranking`;
CREATE TABLE `puestos_ranking` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `misiones_cumplidas_en_el_mes` int DEFAULT NULL,
  `nombre_usuario` varchar(255) DEFAULT NULL,
  `posicion` int DEFAULT NULL,
  `ranking_periodo_id` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FKq8fwr9bpd2ykcmewla2u74d0w` (`ranking_periodo_id`),
  CONSTRAINT `FKq8fwr9bpd2ykcmewla2u74d0w` FOREIGN KEY (`ranking_periodo_id`) REFERENCES `rankings_mensuales` (`id_periodo`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;


-- #########################################################################################
-- 4. BASE incentivos - DATOS DE PRUEBA
-- #########################################################################################

-- Catálogo de insignias (los mismos nombres que precarga FabricaInsignias, así no las duplica)
INSERT INTO `insignias` (id, nombre, imagen, nivel) VALUES
  (1, 'Racha - BRONCE', 'http://localhost:8082/insignias/racha_bronce.png', 'BRONCE'),
  (2, 'Racha - PLATA', 'http://localhost:8082/insignias/racha_plata.png', 'PLATA'),
  (3, 'Racha - ORO', 'http://localhost:8082/insignias/racha_oro.png', 'ORO'),
  (4, 'Completitud - BRONCE', 'http://localhost:8082/insignias/completitud_bronce.png', 'BRONCE'),
  (5, 'Completitud - PLATA', 'http://localhost:8082/insignias/completitud_plata.png', 'PLATA'),
  (6, 'Completitud - ORO', 'http://localhost:8082/insignias/completitud_oro.png', 'ORO'),
  (7, 'Hábil Donador - BRONCE', 'http://localhost:8082/insignias/habil_donador_bronce.png', 'BRONCE'),
  (8, 'Hábil Donador - PLATA', 'http://localhost:8082/insignias/habil_donador_plata.png', 'PLATA'),
  (9, 'Hábil Donador - ORO', 'http://localhost:8082/insignias/habil_donador_oro.png', 'ORO'),
  (10, 'Donaciones Exitosas - BRONCE', 'http://localhost:8082/insignias/donaciones_exitosas_bronce.png', 'BRONCE'),
  (11, 'Donaciones Exitosas - PLATA', 'http://localhost:8082/insignias/donaciones_exitosas_plata.png', 'PLATA'),
  (12, 'Donaciones Exitosas - ORO', 'http://localhost:8082/insignias/donaciones_exitosas_oro.png', 'ORO');
INSERT INTO `donantes_incentivos` (nombre_usuario, nombre_categoria_actual, nombre_visible, total_donaciones, impacto_acumulado) VALUES
  ('1', 'Colaborador', 'Ana García', 5, 5),
  ('2', 'Colaborador', 'Martín López', 2, 2),
  ('3', 'Colaborador', 'Supermercados del Sur S.A.', 3, 3);
INSERT INTO `donaciones_registradas` (id, donante_id, nombre_usuario, subcategoria, organizacion, fecha_ingreso, periodo, cantidad_bienes) VALUES
  (1, '3', 'Supermercados del Sur S.A.', 'Atún en lata', NULL, '2026-07-01', '2026-07', 1),
  (2, '3', 'Supermercados del Sur S.A.', 'Jabón de tocador', NULL, '2026-08-10', '2026-08', 1),
  (3, '3', 'Supermercados del Sur S.A.', 'Pasta dental', NULL, '2026-08-10', '2026-08', 1),
  (4, '1', 'Ana García', 'Fideos secos', NULL, '2026-09-14', '2026-09', 1),
  (5, '1', 'Ana García', 'Arroz', NULL, '2026-09-14', '2026-09', 1),
  (6, '1', 'Ana García', 'Camperas de abrigo', NULL, '2026-10-20', '2026-10', 1),
  (7, '1', 'Ana García', 'Cuadernos', NULL, '2026-10-20', '2026-10', 1),
  (8, '2', 'Martín López', 'Leche larga vida', NULL, '2026-11-05', '2026-11', 1),
  (9, '1', 'Ana García', 'Lápices y colores', NULL, '2026-11-25', '2026-11', 1),
  (10, '2', 'Martín López', 'Calzado', NULL, '2026-12-02', '2026-12', 1);
INSERT INTO `donacion_registrada_bienes` (donacion_id, bien) VALUES
  (1, 'Atún en lata 170 g'),
  (2, 'Jabón de tocador 90 g'),
  (3, 'Pasta dental 90 g'),
  (4, 'Fideos secos 500 g'),
  (5, 'Arroz largo fino 1 kg'),
  (6, 'Campera de abrigo talle M'),
  (7, 'Cuaderno tapa dura 48 hojas'),
  (8, 'Leche larga vida 1 L'),
  (9, 'Caja de lápices de colores x12'),
  (10, 'Zapatillas talle 38');
-- Insignias ganadas al cumplir misiones del nivel Colaborador
INSERT INTO `donantes_incentivos_insignias_ganadas` (donante_incentivos_nombre_usuario, insignias_ganadas_id) VALUES
  ('1', 7),
  ('1', 4),
  ('1', 1),
  ('2', 7),
  ('3', 7),
  ('3', 4);
-- Podios mensuales ya generados (el job corre el día 1 sobre el mes anterior). En octubre Ana
-- cumplió la misión de completitud y en noviembre la de racha. El de octubre tiene dos puestos
-- porque Martín López recién empezó a donar en noviembre.
INSERT INTO `rankings_mensuales` (id_periodo) VALUES
  ('2026-10'),
  ('2026-11');
INSERT INTO `puestos_ranking` (id, ranking_periodo_id, posicion, nombre_usuario, misiones_cumplidas_en_el_mes) VALUES
  (1, '2026-10', 1, 'Ana García', 1),
  (2, '2026-10', 2, 'Supermercados del Sur S.A.', 0),
  (3, '2026-11', 1, 'Ana García', 1),
  (4, '2026-11', 2, 'Martín López', 0),
  (5, '2026-11', 3, 'Supermercados del Sur S.A.', 0);


-- #########################################################################################
-- 5. BASE notificaciones - ESTRUCTURA
-- #########################################################################################
USE notificaciones;

-- Registro de cada notificación enviada (o intentada)
DROP TABLE IF EXISTS `notificaciones`;
CREATE TABLE `notificaciones` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `destinatario` varchar(255) DEFAULT NULL,
  `estado` enum('ENVIADA','FALLIDA','PENDIENTE','RECIBIDA') DEFAULT NULL,
  `fecha_envio` datetime(6) DEFAULT NULL,
  `mensaje` varchar(255) DEFAULT NULL,
  `motivo_fallo` varchar(2000) DEFAULT NULL,
  `nombre_destinatario` varchar(255) DEFAULT NULL,
  `tipo_medio` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;


-- #########################################################################################
-- 6. BASE notificaciones - DATOS DE PRUEBA
-- #########################################################################################

INSERT INTO `notificaciones` (id, destinatario, nombre_destinatario, mensaje, tipo_medio, fecha_envio, estado, motivo_fallo) VALUES
  (1, 'ana.garcia@example.com', 'Ana García', 'Bienvenido a DonaTrack. Ya podés ingresar en http://localhost:3000/login con tu correo y la contraseña temporal que te entregó la administración. En el primer ingreso se te va a pedir que la cambies.', 'EnvioMail', '2026-09-01 09:00:00', 'ENVIADA', NULL),
  (2, 'comedor.lospibitos@example.com', 'Comedor Los Pibitos', 'Se te asignó una donación (Fideos secos) en base a tus necesidades.', 'EnvioMail', '2026-09-15 10:00:01', 'ENVIADA', NULL),
  (3, 'ana.garcia@example.com', 'Ana García', 'Tu donación (Fideos secos) fue asignada a una entidad beneficiaria.', 'EnvioMail', '2026-09-15 10:00:02', 'ENVIADA', NULL),
  (4, 'ana.garcia@example.com', 'Ana García', 'La donación fue entregada correctamente. Comprobante de entrega — fecha/hora: 2026-09-17T11:45, camión responsable: AB123CD.', 'EnvioMail', '2026-09-17 11:45:30', 'ENVIADA', NULL),
  (5, 'comedor.lospibitos@example.com', 'Comedor Los Pibitos', 'La entrega no pudo concretarse (No había nadie en el comedor para recibir la entrega). El caso será revisado.', 'EnvioMail', '2026-11-07 13:10:30', 'ENVIADA', NULL),
  (6, 'martin.lopez@example.com', 'Martín López', 'La entrega no pudo concretarse (No había nadie en el comedor para recibir la entrega). El caso será revisado.', 'EnvioMail', '2026-11-07 13:10:31', 'FALLIDA', 'No se pudo contactar a Brevo para enviar a ''ma***@example.com'': Read timed out'),
  (7, 'admin@donatrack.org', 'Administración DonaTrack', 'La entrega no pudo concretarse (No había nadie en el comedor para recibir la entrega). El caso será revisado.', 'EnvioMail', '2026-11-07 13:10:32', 'ENVIADA', NULL),
  (8, 'escuela12.marianomoreno@example.com', 'Escuela Rural N° 12 Mariano Moreno', 'Tu entrega inició su recorrido. Seguila en tiempo real en el mapa: http://localhost:8080/mapa?camion=AD789GH', 'EnvioMail', '2026-12-10 08:30:30', 'ENVIADA', NULL),
  (9, 'ana.garcia@example.com', 'Ana García', 'Tu entrega inició su recorrido. Seguila en tiempo real en el mapa: http://localhost:8080/mapa?camion=AD789GH', 'EnvioMail', '2026-12-10 08:30:31', 'ENVIADA', NULL),
  (10, 'donaciones@supermercadosdelsur.example.com', 'Supermercados del Sur S.A.', 'Hace más de 20 días que no realizás una donación. ¡Te esperamos para seguir ayudando!', 'EnvioMail', '2026-12-10 09:00:00', 'ENVIADA', NULL);

SET FOREIGN_KEY_CHECKS = 1;
