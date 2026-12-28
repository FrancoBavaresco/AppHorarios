export interface Branch {
  id: number
  name: string
  address: string | null
  active: boolean
  /** Empleados activos con esta sucursal como base. */
  employees: number
  /** Personas que tienen que estar a la vez (1 = no avisa si hay una sola). */
  minStaff: number
}

export interface BranchInput {
  name: string
  address: string | null
  minStaff?: number
}

export interface BranchAssignment {
  branchId: number
  branchName: string
  startDate: string
  endDate: string | null
}
