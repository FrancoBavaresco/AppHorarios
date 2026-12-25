/** «Primeros pasos»: la visita a las plantillas se recuerda en este navegador, por empresa (no hay otro dato que la registre). */
const key = (companyId: number) => `sm.templatesSeen.${companyId}`

export const templatesSeen = (companyId: number) => localStorage.getItem(key(companyId)) === '1'
export const markTemplatesSeen = (companyId: number) => localStorage.setItem(key(companyId), '1')
