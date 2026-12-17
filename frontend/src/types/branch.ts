export interface Branch {
  id: number
  name: string
  address: string | null
  active: boolean
  /** Empleados activos con esta sucursal como base. */
  employees: number
}

export interface BranchInput {
  name: string
  address: string | null
}

export interface BranchAssignment {
  branchId: number
  branchName: string
  startDate: string
  endDate: string | null
}
