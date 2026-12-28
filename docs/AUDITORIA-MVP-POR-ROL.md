# Auditoría del MVP por rol — 27/12/2026

**Hecho el 27/12/2026:** M1, M2, M3, M4, M5 (28/12), M9, M10 y M11. Lo demás sigue pendiente.

Recorrido completo en la copia local con una empresa nueva: dueño, encargado, tres empleados y un franquero, en dos sucursales.

- Circuito completo por la API: **104 comprobaciones, 104 bien** (incluye permisos por rol y separación entre empresas).
- 19 casos límite: todas las respuestas fueron coherentes con las reglas.
- 23 pantallas entre encargado y empleado, en PC (1280 px) y celular (375 px): sin errores ni desbordes.
- Por pantalla: registro de empresa e ingreso por invitación. El resto de las acciones se hizo por la API.
- Tests del backend: 80 de 80.
- No se probó: correo, ingreso con Google, panel de soporte, fichaje (en pausa) ni el servidor publicado.

## Qué puede hacer cada rol

| Función | Dueño | Encargado | Empleado |
|---|---|---|---|
| Registrar la empresa | Sí | — | — |
| Cambiar colores y logo | Sí | No | No |
| Nombrar o quitar encargados | Sí | No | No |
| Alta, baja y traslado de empleados | Sí | Sí | No |
| Armar y publicar horarios | Sí | Sí | No |
| Tener turnos y ver «Mi horario» | No | No | Sí |
| Ver a los compañeros | Todas las sucursales | Todas las sucursales | Su sucursal |
| Intercambios | Aprueba | Aprueba | Pide y responde |
| Vacaciones | Aprueba, abre períodos | Aprueba, abre períodos | Pide |
| Horas extras | Aprueba todas | Aprueba, menos las propias | Pide |
| Estadísticas e informes | De la empresa | De la empresa | Las propias |

## Qué falta o molesta

### Alta
| # | Rol | Qué pasa | Mejora | Esf. |
|---|---|---|---|---|
| M1 | Encargado y empleado | Al aprobar vacaciones, los turnos de esos días siguen asignados. El encargado ve un aviso, pero tiene que sacarlos a mano; mientras tanto el empleado ve el mismo día «Vacaciones» y su turno (en la prueba, 6 días). | Al aprobar, ofrecer dejar esos turnos vacantes, como ya hace la baja. | S/M |
| M2 | Todos | No hay «Mi cuenta»: con la sesión abierta nadie puede cambiar su contraseña ni corregir su nombre o teléfono. La única salida es «Olvidé mi contraseña», que necesita el correo configurado. | Pantalla «Mi cuenta»: contraseña (pidiendo la actual), nombre, teléfono y avisos por correo. | M |

### Media
| # | Rol | Qué pasa | Mejora | Esf. |
|---|---|---|---|---|
| M3 | Encargado | No se puede registrar que alguien faltó o está con licencia, y el empleado no puede avisar que no va. | Marcar ausencia en un turno, con motivo, y dejarlo vacante. | M |
| M4 | Encargado | En una sucursal con poca gente, «trabaja sin compañeros» tapa lo importante: 49 de las 63 alertas del mes. | Mínimo de personas por sucursal, o agrupar en una línea por persona o semana. | S/M |
| M5 | Dueño | Hay un solo dueño y no puede pasar el rol ni sumar otro. Si pierde el acceso o vende, no hay salida desde la app. | Transferir el rol, confirmando con contraseña. | M |
| M6 | Empleado | Los turnos vacantes no se le muestran, así que no puede ofrecerse. El encargado los cubre preguntando por afuera. | Lista de vacantes de su sucursal con «Me ofrezco» y aprobación del encargado. | M |
| M7 | Encargado | Con el fichaje en pausa, las horas trabajadas dependen de que el encargado las confirme. Si no lo hace, las estadísticas quedan incompletas. | Recordatorio semanal de horas sin confirmar, o reactivar el fichaje. | S |

### Baja
- **M8** (empleado) No puede descargar ni imprimir su horario; solo el informe de horas. (S)
- **M9** (empleado) En el celular, la etiqueta «Vacaciones» sale cortada en «Mi horario» y las flechas para cambiar de mes son chicas para el dedo. (S)
- **M10** (empleado) Sin turnos publicados, Inicio repite el mismo mensaje dos veces seguidas. (S)
- **M11** (encargado) Quien entra por el link para sumarse queda sin horas semanales pactadas; hay que acordarse de cargarlas después. Pedirlas al aprobar. (S)

Esfuerzo: **S** = chico, **M** = mediano.

## Orden sugerido
1. M1, M9, M10 y M11.
2. M2.
3. M3 y M4.
4. M5, M6, M7 y M8, según lo que pidan los usuarios.
