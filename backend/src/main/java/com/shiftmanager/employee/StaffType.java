package com.shiftmanager.employee;

/**
 * Tipo de empleado. Los que no son {@link #REGULAR} rotan entre sucursales: se ofrecen en la planilla de
 * cualquier sucursal para agregarlos como fila.
 */
public enum StaffType {
    REGULAR(null), FLOATER("Franquero"), REINFORCEMENT("Refuerzo"), TRIAL("Vendedor a prueba");

    private final String label;

    StaffType(String label) { this.label = label; }

    /** Etiqueta para mostrar; null en el empleado común. */
    public String label() { return label; }

    public boolean rotates() { return this != REGULAR; }
}
