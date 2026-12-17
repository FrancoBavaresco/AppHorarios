import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import EmployeeForm from '../../components/EmployeeForm'
import InviteLinkBox from '../../components/InviteLinkBox'
import { Card } from '../../components/ui'
import { ApiError } from '../../services/api'
import { branchesApi } from '../../services/branches'
import { employeesApi, type EmployeeInput } from '../../services/employees'
import type { Branch } from '../../types/branch'
import type { CreateEmployeeResponse } from '../../types/employee'
import { fullName } from '../../utils/format'

export default function NewEmployeePage() {
  const [result, setResult] = useState<CreateEmployeeResponse | null>(null)
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [message, setMessage] = useState<string | null>(null)
  const [formKey, setFormKey] = useState(0)
  const [branches, setBranches] = useState<Branch[] | null>(null)
  const preselected = Number(useSearchParams()[0].get('branchId')) || undefined

  useEffect(() => {
    branchesApi.list().then(setBranches).catch(() => setMessage('No se pudieron cargar las sucursales.'))
  }, [])

  async function create(input: EmployeeInput) {
    setMessage(null)
    setErrors({})
    try {
      setResult(await employeesApi.create(input))
    } catch (err) {
      if (err instanceof ApiError) {
        setMessage(err.message)
        setErrors(err.fieldErrors)
      } else setMessage('No se pudo conectar con el servidor.')
    }
  }

  return (
    <div className="max-w-2xl space-y-4">
      <Link to="/employees" className="text-sm text-indigo-600 hover:underline">← Empleados</Link>
      <h1 className="text-2xl font-bold">Nuevo empleado</h1>
      <Card>
        {result ? (
          <div className="space-y-4">
            <p className="font-medium">{fullName(result.employee)} fue agregado a la empresa.</p>
            {result.invitation
              ? <InviteLinkBox link={result.invitation} />
              : <p className="text-sm text-slate-600">Ya tenía una cuenta en Shift Manager: puede ingresar con su contraseña actual.</p>}
            <div className="flex flex-wrap gap-3">
              <Link to={`/employees/${result.employee.id}`} className="text-sm font-medium text-indigo-600 hover:underline">Ver ficha</Link>
              <button className="text-sm font-medium text-indigo-600 hover:underline"
                      onClick={() => { setResult(null); setFormKey((k) => k + 1) }}>
                Agregar otro
              </button>
            </div>
          </div>
        ) : !branches ? <p className="text-slate-500">Cargando…</p> : (
          <EmployeeForm key={formKey} withEmail submitLabel="Agregar e invitar" onSubmit={create}
                        serverErrors={errors} serverMessage={message} branches={branches} initialBranchId={preselected} />
        )}
      </Card>
    </div>
  )
}
