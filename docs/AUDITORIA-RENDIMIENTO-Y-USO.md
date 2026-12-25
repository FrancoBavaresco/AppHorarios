# Auditoría de rendimiento y facilidad de uso — 25/12/2026

**Hecho el 25/12/2026 (grupo 1):** R1 (2,1 s → 0,1 s; 12 a la vez, 14 s → 0,1 s), R2 (162 → 38 ms; 12 a la vez,
~0,8 → ~0,1 s), R5 (115 → 26 ms), V1, V2, V8, V9, U6, U8 y U11. **Grupo 2, el mismo día:** U1, U2, U4, U5, U7 y U9.
**Grupo 3, el mismo día:** V3, V4, V5, U3 y U13.
**Grupo 4, el mismo día:** R3, R4, R6, R7, R8, R10, R11, U10, U12, V6 y V7. Medido de nuevo con la misma empresa:
estadísticas de la empresa 2,1 s → 0,46 s, Alertas 0,68 → 0,23 s, Inicio del dueño 0,63–0,71 → 0,21–0,33 s,
clic en la planilla 40–55 → 12 ms.
**Quedan sin hacer:** R9 (pegar 60 turnos ≈ 1,2 s; validar en bloque obliga a duplicar las reglas de `ShiftService.apply`)
y R12 (el primer uso después de prender el servidor).
Lo demás sigue pendiente.

Los tiempos de las tablas son los de antes de esos arreglos. Medido en la PC de desarrollo con una empresa de prueba de
150 empleados, 6 sucursales y 12 meses de horarios (54.750 turnos). Con pocas personas hoy no se nota;
los tiempos crecen con la cantidad de empleados y de meses cargados. En producción pueden variar.

Esfuerzo: **S** = chico, **M** = mediano, **L** = grande.

## Rendimiento

### Alta
| # | Qué pasa | Medido | Mejora | Esf. |
|---|---|---|---|---|
| R1 | Las estadísticas de **una** persona cargan 6 meses de **toda** la empresa y después filtran (`StatisticsService.individual` → `load`). | 2,1 s; con 12 empleados a la vez, **14 s cada uno** | Filtrar por persona en la consulta (turnos, registros y horas extras). | S |
| R2 | «Mi horario» e Inicio del empleado (`CalendarService.view` con `mine`) traen los turnos de toda la empresa. Es la pantalla más usada. | 162 ms; 12 a la vez, ~0,8 s | Consulta propia para `mine`. | S |
| R3 | Alertas: por cada sucursal se vuelven a leer los turnos y las fichas de toda la empresa (`ScheduleIssuesService.issues`). Lo sufren Alertas e Inicio del dueño. | 566 ms y 593–725 ms, 28 y 38 consultas | Leer una vez y repartir por sucursal; o filtrar por las personas del calendario. | M |

### Media
| # | Qué pasa | Medido | Mejora | Esf. |
|---|---|---|---|---|
| R4 | Estadísticas de la empresa trae 6 meses de turnos completos para sumar horas. | 2,3 s | Tendencia sumada en la base; en detalle, solo el mes elegido. | M |
| R5 | La lista de empleados hace una consulta por persona. | 155 consultas, 115 ms | Traer todo junto (`join fetch`). | S |
| R6 | Cada cambio en la planilla recarga 4 cosas: planilla (242 KB), alertas, historial y versiones, y bloquea la barra mientras tanto. | guardar 70 ms + recargar ~430 ms | Mostrar el cambio al instante y recalcular las alertas de fondo; versiones e historial solo al abrir su pestaña. | M |
| R7 | Cada clic en la planilla redibuja las 806 celdas. | 40–55 ms por clic en PC; más en un celular | Separar y memorizar las filas. | M |
| R8 | «Compañeros» (dueño) y la planilla de horas envían todas las sucursales y los datos completos. | 1,6 MB y 1,9 MB sin comprimir | Pedir la sucursal desde el primer momento; paginar u omitir campos. | S/M |

### Baja
- **R9** Pegar o aplicar una plantilla valida turno por turno: 60 turnos ≈ 1,2 s. Validar en bloque. (M)
- **R10** El historial de una sucursal trae todo desde el principio (403 KB) y la lista de versiones lee también cada copia guardada. Paginar y no leer la copia. (S)
- **R11** El contador de avisos consulta cada minuto aunque la pestaña esté oculta. Pausarlo. (S)
- **R12** El primer uso después de prender el servidor es más lento (guardar un turno: 1,2 s la primera vez, 70 ms después). (S)

**Lo que está bien:** la app pesa 150 KB comprimida, los gráficos se bajan solo en Estadísticas, los archivos quedan
en caché un año y casi todas las demás pantallas responden en menos de 100 ms.

## Que se entienda cómo se usa

### Alta
| # | Qué pasa | Mejora | Esf. |
|---|---|---|---|
| U1 | **El menú «Horarios» no lleva a los horarios**, sino a las plantillas (Mañana, Tarde…). Los horarios están en Sucursales → sucursal → mes. En Inicio, «Ir a horarios» lleva a Sucursales. | «Horarios» = calendarios por sucursal y mes; las plantillas pasan a llamarse «Plantillas». | M |
| U2 | **Dueño nuevo sin guía:** ve cuatro indicadores en cero y listas vacías. | Lista «Primeros pasos» en Inicio: 1) sucursal, 2) invitar personal, 3) plantillas, 4) crear el horario, 5) publicarlo. Se tilda sola y desaparece. | M |
| U3 | **La sesión vence a las 8 horas:** el empleado que mira su turno una vez por día tiene que ingresar siempre. | Sesión larga («Mantener la sesión») que se renueva con el uso; sigue cerrándose al cambiar la contraseña o dar de baja. | M |

### Media
| # | Qué pasa | Mejora | Esf. |
|---|---|---|---|
| U4 | Tocar un turno para proponer un intercambio no se descubre: solo está explicado en texto. | Botón «Proponer un intercambio» en Intercambios que abra el selector de turno. | S |
| U5 | El empleado ve «Diferencia −40 h» en naranja, como si debiera horas, cuando solo falta que el encargado las registre (el fichaje está en pausa). | Mostrarla solo si la empresa registra horas, o decir «Faltan registrar 5 turnos». | S |
| U6 | «Fichaje – Próximamente» ocupa lugar en el Inicio de todos los días. | Ocultarlo hasta que funcione. | S |
| U7 | Al dueño el menú le dice «Compañeros», que es la planilla de su personal en solo lectura. | «Planilla del personal» para dueño y encargado. | S |
| U8 | Dentro de un calendario el menú no marca dónde estás y en el celular dice «Menú / Menú». | Marcar la sección correspondiente. | S |
| U9 | Las tarjetas de Sucursales no dicen si el mes está publicado, en borrador o sin crear. | Mostrar el estado y un acceso directo «Abrir diciembre». | S |

### Baja
- **U10** Las confirmaciones usan el cartel gris del navegador (11 lugares). Usar el diálogo de la app, con el botón diciendo la acción («Dar de baja»). (M)
- **U11** No se puede ver la contraseña al escribirla. Agregar «Mostrar». (S)
- **U12** Todas las pestañas del navegador se llaman «Shift Manager». Poner el nombre de la pantalla. (S)
- **U13** No se puede instalar como app en el celular (falta el manifiesto y los íconos). (S)

## Que sea cómodo de ver

| # | Qué pasa | Mejora | Prior. | Esf. |
|---|---|---|---|---|
| V1 | En la planilla, al bajar **se pierden los días**: con 25 personas mide 1.355 px y el encabezado no queda fijo. | Encabezado de días y columna de nombres siempre a la vista. | Alta | S/M |
| V2 | El editor abre en el día 1 aunque sea 25. «Compañeros» ya abre en hoy. | Abrir en hoy, reutilizando lo de «Compañeros». | Alta | S |
| V3 | En el celular, el editor muestra **2 filas y 3 días**: encabezado, botones y barra ocupan el resto. | Encabezado en un renglón, acciones en «Más», barra solo con una celda elegida y vista Semana por defecto. | Alta | M |
| V4 | Hay mucho texto muy chico: 187 usos de 12 px y 17 de 10 px, varios en gris claro y con explicaciones importantes. | Mínimo 14 px para explicaciones y 12 px para etiquetas; gris más oscuro. | Media | M |
| V5 | Botones difíciles de tocar en el celular: enlaces de 19–20 px y Salir, avisos y tema de 32 px. | Zona táctil de al menos 44 px. | Media | S |
| V6 | El rojo de marca se usa también para enlaces, botones, encabezado, errores y borrar: lo peligroso no se distingue. | Enlaces neutros o subrayados; rojo pleno solo para la acción principal y lo destructivo con ícono. | Media | M |
| V7 | La comparación entre empleados pone un grupo de barras por persona: con 150 no se puede leer. | Los 10 con mayor diferencia y buscador; el resto en la tabla. | Media | S |
| V8 | «Mis estadísticas» se pasa 6 px del ancho en el celular. | Corregir las dos tarjetas de gráficos. | Baja | S |
| V9 | En «Mi horario» del celular «Franco» sale cortado los domingos. | Letra más chica o «F». | Baja | S |

## Orden sugerido
1. **Rápidas y de mucho efecto:** R1, R2, R5, V1, V2, U6, U8, U11, V8, V9.
2. **Que se entienda:** U1, U7, U9, U2, U4, U5.
3. **Celular:** V3, V5, V4, U3, U13.
4. **Para crecer:** R3, R4, R6, R7, R8 y el resto.
