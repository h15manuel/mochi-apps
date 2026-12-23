# Anime Tracker — Recopilación de la conversación y especificación del proyecto

> **Tipo de archivo:** recopilación organizada del contexto y decisiones disponibles de la conversación.
>
> **Importante:** este documento no es una transcripción literal, mensaje por mensaje. Resume y consolida los acuerdos, requisitos y propuestas que están disponibles en el contexto de la conversación.

## 1. Objetivo del proyecto

Crear una aplicación Android personal para organizar y hacer seguimiento de anime. El catálogo debe agrupar cada franquicia en una ficha principal, evitando que temporadas, películas, OVAs y especiales aparezcan como títulos independientes y desordenados en los resultados principales.

La aplicación debe permitir:
- Descubrir y buscar anime.
- Agrupar títulos por franquicia.
- Consultar temporadas, películas, OVAs, especiales y producciones relacionadas.
- Registrar el progreso individual por producción, temporada y episodio.
- Consultar calendarios y próximos estrenos.
- Convertir horarios a la zona horaria de Chile.
- Consultar disponibilidad por plataforma y país cuando existan datos verificables.
- Gestionar carátulas y fondos.
- Exportar e importar datos.
- Respaldar la biblioteca y, opcionalmente, sincronizarla entre dispositivos.
- Integrarse con TMPlayer mediante mecanismos Android documentados, si es técnicamente posible.

## 2. Decisiones confirmadas

- Plataforma: **Android exclusivamente**.
- Fuentes de información: **evaluar proveedores** según cobertura, fiabilidad, condiciones, autenticación y ventajas.
- Respaldo y sincronización: **ambos**. Deben existir copias manuales (CSV/JSON y respaldo completo) y sincronización automática opcional en la nube.
- La aplicación debe seguir funcionando localmente aunque fallen las fuentes externas.
- Se prefiere evitar dependencias innecesarias de APIs públicas y claves personales, pero se evaluarán fuentes cuando aporten valor.
- Los datos personales de seguimiento no deben enviarse a proveedores externos.

## 3. Organización del catálogo

### Franquicia como ficha principal

Ejemplo conceptual: buscar “Shingeki no Kyojin” debe mostrar una ficha principal de la franquicia. Dentro se organizan sus producciones:
- Series y temporadas.
- Partes de una temporada.
- Películas.
- OVAs.
- Especiales.
- Historias paralelas o complementarias.
- Adaptaciones y otras producciones relacionadas.

No se debe forzar toda la franquicia a una única secuencia lineal. Una franquicia puede contener varias producciones independientes. Las relaciones deben ser tipadas, por ejemplo:
- Secuela.
- Precuela.
- Adaptación.
- Recopilatoria.
- Historia paralela.
- Complementaria.

Los nombres y agrupaciones de Shingeki no Kyojin que se mencionaron en la conversación eran ejemplos ilustrativos, no un catálogo completo ni una fuente definitiva.

### Progreso independiente

Cada producción debe conservar su propio seguimiento. Ver una película no debe marcar automáticamente una temporada como vista. La ficha de franquicia puede mostrar un resumen agregado, pero no debe alterar los registros individuales.

## 4. Seguimiento personal

Estados propuestos:
- Pendiente.
- Viendo.
- En pausa.
- Completado.
- Abandonado.
- Repetición.

Datos por producción:
- Episodio actual.
- Total de episodios conocidos.
- Fecha de inicio.
- Fecha de finalización.
- Puntuación personal.
- Notas.
- Favorito.
- Historial y estadísticas.

El progreso debe poder corregirse hacia atrás. En conflictos de sincronización no se debe asumir que el número de episodio más alto siempre es el correcto.

## 5. Calendario y disponibilidad

- Calendario por día, semana y temporada.
- Próximos estrenos y episodios.
- Horarios convertidos a la zona `America/Santiago`.
- Diferenciar la emisión original japonesa de la disponibilidad efectiva en Chile.
- Mostrar plataforma y país cuando se disponga de información fiable.
- Cada dato de disponibilidad debería incluir fuente y fecha de verificación.
- No inventar horarios, plataformas ni disponibilidad.
- Si una fuente externa falla, conservar los datos locales y mostrar claramente que la información no pudo verificarse.

## 6. Integración con TMPlayer

Repositorio de referencia proporcionado:
https://github.com/dracu-lah/TMPlayer

TMPlayer se considera un reproductor de vídeos de Telegram. La integración prevista:
1. Comprobar si la aplicación está instalada.
2. Investigar los mecanismos Android documentados que permitan abrirla o pasarle una búsqueda.
3. Si la integración directa no está disponible, ofrecer copiar el título y permitir que el usuario lo busque manualmente.
4. No inventar intents, esquemas URI ni endpoints.
5. No acceder a contenido privado ni incorporar el reproductor dentro de Anime Tracker.

## 7. Referencia visual

Repositorio proporcionado:
https://github.com/realidkroo/Mochy-Music

Se utilizará como referencia estética y de lenguaje visual: carátulas protagonistas, tarjetas, blur, transparencias, animaciones y composición visual. No se debe copiar su implementación ni asumir detalles de licencia sin verificarlos.

### Dirección visual propuesta
- Tema oscuro predeterminado.
- Material 3 personalizado, evitando el aspecto genérico.
- Fondo con blur y transparencias sutiles.
- Carátulas grandes y protagonistas.
- Degradados y colores dinámicos asociados al anime.
- Tarjetas redondeadas.
- Animaciones suaves.
- Espaciado y componentes consistentes.
- Accesibilidad y buen contraste.
- Opción para reducir animaciones o desactivar blur.

## 8. Pantallas principales propuestas

### 8.1 Inicio
Objetivo: mostrar rápidamente qué está viendo el usuario y qué viene próximamente.

Elementos propuestos:
- Cabecera con saludo, búsqueda o acceso rápido.
- Tarjeta destacada de “Continuar viendo”.
- Progreso del episodio actual.
- Próximos episodios de la biblioteca.
- Estrenos de hoy.
- Actividad reciente o añadidos recientes.
- Accesos a la biblioteca y al calendario.

### 8.2 Explorar
Objetivo: descubrir anime sin duplicar franquicias.

Elementos propuestos:
- Barra de búsqueda.
- Filtros por temporada, año, género, formato y estado.
- Secciones de temporada actual y tendencias, solo si hay fuentes fiables.
- Resultados agrupados por franquicia.
- Al abrir un resultado, mostrar la ficha de franquicia con sus producciones relacionadas.

### 8.3 Ficha de franquicia/anime
Objetivo: concentrar la información y el seguimiento.

Elementos propuestos:
- Portada o imagen principal grande.
- Título y sinopsis.
- Resumen del progreso personal.
- Estado general de seguimiento.
- Información de disponibilidad, si está verificada.
- Acción “Buscar en TMPlayer” con alternativa de copiar el título.
- Secciones o pestañas para Temporadas, Películas, OVAs y Especiales.
- Cada producción con su progreso independiente.
- Relaciones entre producciones claramente indicadas.

### 8.4 Calendario
Objetivo: visualizar emisiones y estrenos.

Elementos propuestos:
- Selector de día, semana y temporada.
- Horarios en hora chilena.
- Nombre del anime y episodio.
- Plataforma y país cuando estén confirmados.
- Estado de la información: confirmado, estimado o sin verificar.
- Acceso a la ficha de franquicia.

### 8.5 Biblioteca
Objetivo: administrar la colección personal.

Elementos propuestos:
- Vistas o filtros por Viendo, Pendiente, En pausa, Completado, Abandonado y Repetición.
- Progreso por producción.
- Orden por actividad reciente, título, puntuación o progreso.
- Filtros y búsqueda.
- Acceso a estadísticas e historial.

### 8.6 Ajustes
Aunque inicialmente se propuso una navegación inferior con Inicio, Explorar, Calendario, Biblioteca y Ajustes, se puede evaluar dejar Ajustes en el avatar o icono superior para liberar espacio. La decisión final debe mantener una navegación consistente.

Secciones propuestas:
- Fuentes de datos.
- Sincronización.
- Respaldo e importación/exportación.
- Notificaciones.
- Apariencia y accesibilidad.
- Privacidad.
- Zona horaria.
- Diagnóstico de fuentes e integraciones.

## 9. Arquitectura técnica propuesta

Stack Android:
- Kotlin.
- Jetpack Compose.
- Material 3 personalizado.
- Room/SQLite.
- DataStore.
- Coil.
- Navigation Compose.
- Retrofit + OkHttp.
- Coroutines + Flow.
- WorkManager.
- `java.time`.

Principios:
- Arquitectura modular por capas.
- Local-First: Room es la fuente principal de datos.
- Las pantallas no consultan APIs directamente; usan casos de uso/repositorios.
- Integraciones externas desacopladas.
- Caché y fallback manual.
- La app debe funcionar sin conexión para las funciones basadas en datos guardados.

### Interfaces de proveedores

ProviderManager con interfaces independientes:
- `CatalogProvider`
- `ArtworkProvider`
- `ScheduleProvider`
- `AvailabilityProvider`

Evaluar cada proveedor según:
- Autenticación requerida.
- Cobertura de títulos y regiones.
- Calidad de carátulas.
- Temporadas y episodios.
- Identificadores externos.
- Límites de uso.
- Estabilidad y continuidad.
- Términos y atribución.
- Cobertura de disponibilidad en Chile.

No incluir claves administrativas o secretas dentro del APK.

## 10. Modelo de datos conceptual

Entidades mencionadas:
- `Franchise`
- `Production`
- `Season`
- `Episode`
- `TitleAlias`
- `ExternalId`
- `UserTracking`
- `Platform`
- `Availability`
- `ScheduleEvent`
- `Artwork`

El modelo debe permitir:
- Varias producciones dentro de una franquicia.
- Relaciones tipadas entre producciones.
- Alias y títulos en distintos idiomas.
- IDs externos de distintas fuentes.
- Seguimiento independiente por producción.
- Horarios y disponibilidad con fuente, región y fecha de verificación.
- Varias imágenes por producción o franquicia.

## 11. Almacenamiento, respaldo y sincronización

### Almacenamiento local
- Room como base principal.
- DataStore para preferencias.
- Caché de datos e imágenes.
- La app debe seguir siendo útil si no hay internet.

### Exportación e importación
- CSV para edición sencilla.
- JSON para conservar relaciones y estructura.
- ZIP para respaldo completo.

El ZIP de respaldo completo podría incluir:
- Manifest.
- Franquicias.
- Producciones.
- Temporadas.
- Episodios.
- Seguimiento.
- Favoritos.
- Puntuaciones.
- Ajustes.
- Imágenes opcionales.

La importación debe:
- Validar datos.
- Detectar duplicados.
- Permitir combinar sin borrar los datos existentes.
- Informar conflictos.
- Evitar sobrescrituras silenciosas.

### Sincronización en nube
- `SyncEngine` independiente del proveedor.
- Evaluar Supabase y WebDAV como alternativas opcionales.
- Detección de conflictos.
- Historial o versiones recuperables.
- No decidir automáticamente que un progreso más alto gana siempre.

## 12. Seguridad y privacidad

- No insertar secretos administrativos en el APK.
- No enviar datos personales de seguimiento a servicios de catálogo.
- Solicitar permisos mínimos.
- Explicar qué datos se sincronizan y con qué proveedor.
- Permitir usar la aplicación sin activar sincronización.
- Diagnóstico de proveedores sin filtrar datos privados.

## 13. Estructura modular sugerida

Módulos de base:
- `app`
- `core/model`
- `core/database`
- `core/network`
- `core/designsystem`
- `core/common`
- `core/notifications`
- `core/sync`

Datos:
- `data/catalog`
- `data/tracking`
- `data/schedule`
- `data/availability`
- `data/artwork`
- `data/backup`

Dominio:
- `domain`

Funciones:
- `feature/home`
- `feature/explore`
- `feature/anime`
- `feature/calendar`
- `feature/library`
- `feature/statistics`
- `feature/settings`

Integración:
- `integration/tmplayer`

Documentación:
- `docs`

## 14. Fases de desarrollo recomendadas

1. **Fundamentos:** proyecto Android, arquitectura, navegación, base de datos y design system.
2. **Catálogo:** franquicias, producciones, temporadas, películas, OVAs, especiales, búsqueda y carátulas.
3. **Biblioteca:** seguimiento, favoritos, puntuaciones, historial y estadísticas.
4. **Fuentes externas:** proveedores de catálogo e imágenes, con caché y fallback.
5. **Calendario:** horarios chilenos, disponibilidad, plataformas y notificaciones.
6. **Integraciones y respaldo:** TMPlayer, importación/exportación y nube.
7. **Calidad:** pruebas, rendimiento, seguridad y generación del APK.

## 15. Instrucciones importantes para Claude Code

- No comenzar implementando todo de una vez.
- Primero inspeccionar el repositorio y proponer un plan de implementación.
- Mantener una arquitectura coherente y responsabilidades separadas.
- Crear un design system reutilizable antes de construir todas las pantallas.
- No duplicar componentes ni lógica.
- No inventar APIs, endpoints, intents, datos de catálogo ni horarios.
- Añadir pruebas para reglas de agrupación, progreso, importación y sincronización.
- Entregar avances por fases, con compilación y pruebas al terminar cada una.
- Mantener documentación de decisiones técnicas y limitaciones.
- Priorizar una app funcional localmente antes de integrar servicios externos.

## 16. Estado de la conversación y siguiente paso

Se acordó continuar con el diseño de las pantallas principales antes de pasar a la programación. La última propuesta fue diseñar Inicio, Explorar, Ficha de anime, Calendario y Biblioteca, y luego convertirlas en instrucciones concretas para Claude Code.

El usuario respondió “Bueno”, aceptando continuar con ese diseño.

---

**Fin de la recopilación disponible.**
