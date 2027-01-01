import { useEffect, useState, type ReactNode } from 'react'
import { Link } from 'react-router-dom'
import { Card } from '../components/ui'
import { usePageTitle } from '../hooks/usePageTitle'
import { authConfig } from '../services/authConfig'

/**
 * Qué datos se guardan, quién los ve y cómo pedir que se borren. Se puede abrir sin sesión.
 * Si cambia lo que la app guarda o quién lo ve, actualizar este texto (y PersonalDataService si es un dato nuevo).
 */
export default function PrivacyPage() {
  usePageTitle('Privacidad')
  const [config, setConfig] = useState<{ contact: string | null; google: boolean }>({ contact: null, google: false })
  useEffect(() => { authConfig().then((c) => setConfig({ contact: c.privacyContact, google: !!c.googleClientId })) }, [])

  return (
    <main className="min-h-svh px-4 py-8">
      <div className="mx-auto max-w-2xl space-y-4">
        <div>
          <Link to="/" className="text-sm link">← Volver a Shift Manager</Link>
          <h1 className="mt-3 text-2xl font-bold">Privacidad</h1>
          <p className="mt-1 text-slate-600">Qué datos tuyos guarda la app, quién los ve y cómo pedir que se borren.</p>
        </div>

        <Section title="Qué se guarda">
          <List items={[
            <><b>Tu cuenta:</b> nombre, correo y contraseña. La contraseña se guarda cifrada: nadie la puede leer.{config.google && ' Si entrás con Google, también un código que identifica esa cuenta.'}</>,
            <><b>Tu trabajo:</b> teléfono, código y fecha de ingreso si se cargaron, sucursal, turnos, horas trabajadas, horas extras, intercambios y vacaciones.</>,
            <><b>Tus ausencias:</b> los días, el motivo que elegís (por ejemplo, enfermedad) y la nota si escribís una. Escribí solo lo necesario.</>,
            <><b>Notas del encargado:</b> observaciones sobre tu ficha o tus turnos.</>,
            <><b>Un historial de cambios:</b> quién hizo cada modificación y cuándo.</>,
          ]} />
          <p>La app no muestra publicidad, no vende datos y no te sigue por otros sitios. En tu navegador guarda la sesión y algunas preferencias, como el modo oscuro.</p>
        </Section>

        <Section title="Quién lo ve">
          <List items={[
            <><b>El dueño y los encargados de tu empresa:</b> todo lo anterior, menos tu contraseña. Lo usan para organizar los horarios.</>,
            <><b>Tus compañeros:</b> tu nombre y tus turnos publicados. No ven tu teléfono, las notas ni el motivo de tus ausencias.</>,
            <><b>Otras empresas que usan la app:</b> nada.</>,
            <><b>Quien administra el servidor:</b> su panel muestra cifras de cada empresa, sin nombres. Tiene acceso técnico a la base y a sus copias de seguridad para mantener el servicio.</>,
          ]} />
          <p>Los avisos por correo salen por un servicio de correo, que recibe tu dirección y el texto del aviso. Los podés apagar en «Mi cuenta».{config.google && ' El botón de Google lo carga Google y se rige por sus propias condiciones.'}</p>
        </Section>

        <Section title="Cuánto tiempo">
          <p>Mientras trabajes en la empresa y también después de la baja, porque la empresa puede necesitar o tener que conservar sus registros de trabajo. Se dejan de guardar cuando se borran a pedido.</p>
          <p>Las copias de seguridad se reemplazan con el tiempo, en general en unas dos semanas. Hasta entonces pueden contener datos ya borrados.</p>
        </Section>

        <Section title="Ver, corregir o borrar tus datos">
          <List items={[
            <><b>Ver y corregir:</b> en «Mi cuenta» cambiás tu nombre, teléfono y contraseña. Lo demás, pedíselo a tu encargado.</>,
            <><b>Borrar:</b> pedilo desde «Mi cuenta», en «Mis datos personales». Le llega a quien administra tu empresa, que decide y lo hace al darte de baja.</>,
            <><b>Si ya no trabajás ahí</b> y no podés entrar, pedíselo directamente a la empresa.</>,
          ]} />
          <p>Al borrar se quitan tu nombre, correo, teléfono, notas y motivos de ausencias. Los turnos y las horas quedan en los registros de la empresa como «Persona borrada». Si usás la misma cuenta en otra empresa, ahí no cambia nada. No se puede deshacer.</p>
          {config.contact && <p>Por otras consultas escribí a <a href={`mailto:${config.contact}`} className="link wrap-anywhere">{config.contact}</a>.</p>}
          <p>En Argentina, la Ley 25.326 protege tus datos personales. Si no te responden, podés reclamar ante la Agencia de Acceso a la Información Pública.</p>
        </Section>
      </div>
    </main>
  )
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <Card className="space-y-3 text-[15px] leading-relaxed">
      <h2 className="text-lg font-semibold">{title}</h2>
      {children}
    </Card>
  )
}

function List({ items }: { items: ReactNode[] }) {
  return <ul className="list-disc space-y-2 pl-5">{items.map((x, i) => <li key={i}>{x}</li>)}</ul>
}
