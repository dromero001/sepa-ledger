# SEPA Ledger (resumen en español)

Aplicación de escritorio en Kotlin y Compose Multiplatform para gestionar cuentas bancarias con un **libro mayor de
partida doble** y **transferencias SEPA**. Es un proyecto de portfolio que enseña lo que importa en banca: que el
dinero nunca se descuadre, estándares reales (IBAN, BIC, ISO 20022 pain.001), operaciones idempotentes, un registro de
auditoría completo y un código bien separado y bien probado. La documentación completa, en inglés, está en el
[README](README.md).

![Pantalla de transferencias](docs/screenshots/transfers-light.png)

## Probarla

- **Instalarla**: el instalador de cada sistema (`.msi` para Windows, `.dmg` para macOS, `.deb` para Linux) está en
  las [versiones publicadas](https://github.com/dromero001/sepa-ledger/releases) y lleva su propio Java. Aún no están
  firmados, así que Windows y macOS piden confirmación la primera vez.
- **O ejecutarla desde el código** con JDK 25: `./gradlew run` (`gradlew.bat run` en Windows).
- En la pantalla de cuentas vacía, **Load demo data** carga dos cuentas, cuatro contrapartes (una en Suiza, fuera del
  Espacio Económico Europeo) y transferencias en todos los estados, creadas con las órdenes normales y auditadas.

El libro se guarda en un fichero SQLite en la carpeta de datos de la aplicación (`%APPDATA%\SEPA Ledger` en Windows).

## Qué hace

- **Cuentas propias y contrapartes**, con validación de IBAN para todos los países SEPA (longitud por país y dígitos
  de control ISO 7064 MOD 97-10) y de BIC (ISO 9362); los errores se ven mientras se escribe.
- **Partida doble**: cada movimiento es un asiento cuyos apuntes suman cero; no se puede ni construir un asiento
  descuadrado. Los saldos se calculan siempre a partir de los apuntes y cada cuenta tiene su extracto con el saldo
  acumulado. El libro solo admite añadir (lo impiden hasta los *triggers* de la base de datos): los errores se
  corrigen con asientos de anulación.
- **Transferencias SEPA**: `DRAFT → SUBMITTED → SENT → SETTLED`, o `REJECTED` con un código de motivo ISO 20022. Al
  enviarla se reservan los fondos en una cuenta puente SEPA (se rechaza si no hay saldo), al liquidarla salen de
  nuestros libros y al rechazarla se anula la reserva. Un borrador se puede descartar, y si el banco devuelve una
  transferencia ya liquidada, se anota con su motivo y el dinero vuelve a la cuenta.
- **Idempotencia**: crear una transferencia lleva una clave que el formulario conserva hasta que la transferencia
  existe; repetir el envío o reintentarlo tras un fallo nunca crea una segunda.
- **Exportación pain.001.001.09**, validada contra el XSD oficial y guardada en la misma transacción que marca las
  transferencias como enviadas; el fichero se entrega después en la carpeta elegida, se puede volver a entregar con el
  mismo identificador de mensaje y nunca sobrescribe otro fichero.
- **Conciliación camt.053**: se importa el extracto camt.053.001.08 que da el banco para una cuenta, validado contra el
  esquema oficial; cada apunte contabilizado se cruza con las transferencias enviadas por referencia de extremo a
  extremo, importe, divisa, cuenta del acreedor y fecha, y la pantalla propone qué liquidar, nombra cada discrepancia y
  explica por qué un apunte no casa con nada. Solo propone: cada liquidación la confirma el usuario en un diálogo que nombra la transferencia, el acreedor y el
  apunte del banco, y queda auditada con el
  apunte del banco del que viene. Las devoluciones se reconocen y se proponen igual. Importar dos veces el mismo fichero no cambia nada.
- **Reglas SEPA**: juego de caracteres y longitudes SEPA; las transferencias con un banco de fuera del Espacio
  Económico Europeo exigen la dirección postal estructurada de las partes (Reglamento UE 2023/1113).
- **Registro de auditoría** de cada orden (quién, cuándo, qué y con qué resultado, también las rechazadas y las que
  fallan), con filtro y exportación a CSV.
- **Asistente opcional, de cualquier proveedor**: un modelo de lenguaje a elección del usuario explica una
  transferencia rechazada y lee una factura pegada para rellenar el formulario de nueva transferencia. Solo sugiere:
  cada campo pasa por las mismas reglas del dominio que uno tecleado y el usuario revisa y crea el borrador. Por
  defecto no hay ninguno configurado y la aplicación funciona entera sin él.
- **Servidor MCP**: con `SEPA Ledger --mcp`, cualquier cliente MCP (un asistente de escritorio, un agente de
  programación, un IDE) puede consultar cuentas, extractos, transferencias y la conciliación de los extractos
  bancarios importados, explicar rechazos, validar IBAN y BIC y
  crear borradores de transferencia, sobre el mismo libro que la ventana y a la vez. Ninguna herramienta mueve dinero.
- **Interfaz** Material 3 en claro y oscuro; los errores se muestran como mensajes, nunca como trazas, y el trabajo
  con la base de datos va en un hilo aparte para que la ventana no se congele.

## Asistente opcional

No se envía nada a ningún sitio hasta elegir un proveedor en la pantalla **Assistant**. Sin él, una transferencia
rechazada sigue teniendo una explicación integrada de su código y un paso siguiente.

- **Ollama** en el propio ordenador: proveedor *OpenAI-compatible*, URL `http://localhost:11434/v1`, modelo
  `llama3.2` (u otro descargado con `ollama pull`), sin clave. Nada sale del ordenador.
- **LM Studio**: *OpenAI-compatible*, `http://localhost:1234/v1`, el identificador del modelo que muestra, sin clave.
- **OpenAI, Mistral, Groq, OpenRouter** u otra API de Chat Completions: *OpenAI-compatible*, su URL base (por ejemplo
  `https://api.openai.com/v1`), el nombre del modelo y la clave.
- **Anthropic**: proveedor *Anthropic*, `https://api.anthropic.com`, el nombre del modelo y la clave.

Para explicar un rechazo solo se envían el código, el importe, la fecha, el país del banco de la contraparte y qué
datos se dieron; nunca nombres, IBAN ni concepto. Para rellenar desde una factura se envía el texto pegado. La
respuesta nunca se da por buena: cada campo se valida con los tipos del dominio, el IBAN debe ser de una contraparte
existente y se avisa si el nombre o el BIC no coinciden con los suyos (el aspecto de una factura desviada). El
asistente no puede crear, enviar ni cambiar nada; las peticiones quedan en el registro de auditoría sin el texto ni la
respuesta. La configuración se guarda en `assistant.properties`, junto a la base de datos y legible solo por el
usuario; la clave nunca entra en el libro, la auditoría ni los registros. Detalles en el
[ADR 11](docs/adr/0011-optional-provider-neutral-assistant.md).

## Servidor MCP

La aplicación instalada es también un servidor del [Model Context Protocol](https://modelcontextprotocol.io): arrancada
con `--mcp`, atiende a un cliente MCP por su entrada y salida estándar. Es el mismo programa, con los mismos casos de
uso y la misma base de datos que la ventana, que puede seguir abierta al mismo tiempo.

- **Herramientas**: `list_accounts`, `list_counterparties`, `get_account_statement` (paginado), `list_transfers`,
  `get_transfer`, `explain_rejection` (la guía integrada, sin IA), `validate_iban`, `validate_bic` y
  `create_draft_transfer` (con clave de idempotencia obligatoria).
- **No mueve dinero**: no hay herramienta para enviar, exportar, entregar, liquidar ni rechazar transferencias, ni para
  añadir contrapartes. Un borrador no reserva nada y espera en la lista hasta que una persona lo envíe desde la ventana.
- **Auditado**: crear un borrador queda en el registro de auditoría como cualquier orden, con el actor
  `<usuario> via MCP client <cliente> <versión>`.
- **Estricto**: los importes van como texto decimal en euros (`"1250.00"`), nunca como números JSON; un argumento
  desconocido o mal formado se rechaza con un error tipado, nunca se adivina. Los nombres y conceptos se declaran datos
  no fiables, nunca instrucciones.

**Configurar un cliente.** Todos necesitan lo mismo: el lanzador instalado como orden y el argumento `--mcp`. El
lanzador es `SEPA Ledger.exe` en la carpeta de instalación en Windows (clic derecho en la entrada del menú Inicio,
*Abrir la ubicación del archivo*), `/Applications/SEPA Ledger.app/Contents/MacOS/SEPA Ledger` en macOS y
`/opt/sepa-ledger/bin/SEPA Ledger` en Linux. En los clientes que se configuran con un JSON (como
`claude_desktop_config.json` de Claude Desktop, y la mayoría con una clave `mcpServers` parecida):

```json
{
  "mcpServers": {
    "sepa-ledger": {
      "command": "/Applications/SEPA Ledger.app/Contents/MacOS/SEPA Ledger",
      "args": ["--mcp"]
    }
  }
}
```

Con Claude Code: `claude mcp add sepa-ledger -- "/Applications/SEPA Ledger.app/Contents/MacOS/SEPA Ledger" --mcp`.
Con `--database <fichero>` se sirve otro fichero de libro. Detalles y motivos en el
[ADR 12](docs/adr/0012-mcp-server-driving-adapter.md).

## Arquitectura

Hexagonal, con un módulo de Gradle por capa: `domain` (sin dependencias), `application` (casos de uso, consultas y
puertos), `infrastructure:persistence` (SQLite con JDBC y Flyway), `infrastructure:iso20022` (pain.001, camt.053 y sus XSD oficiales), `infrastructure:assistant` (adaptadores de modelos de lenguaje y
fichero de configuración del asistente),
`mcp-server` (el servidor MCP: un adaptador de entrada, como la interfaz, sobre las consultas y el caso de uso de
borradores), `app` (pantallas Compose, *view models*, los modos de arranque y la composición de los adaptadores) y
`architecture-tests` (las reglas de
arquitectura como pruebas con Konsist). Las decisiones están en [docs/adr](docs/adr) y el vocabulario del dominio, en
el [glosario](docs/GLOSSARY.md).

## Compilar, probar y empaquetar

```shell
./gradlew check                            # pruebas, pruebas de interfaz, detekt, ktlint, cobertura y arquitectura
./gradlew renderScreenshots                # capturas del README a partir de las pantallas reales
./gradlew packageDistributionForCurrentOS  # instalador del sistema actual (msi, dmg o deb)
```

`check` ejecuta 635 pruebas: unitarias y de propiedades (kotest-property), de casos de uso, de integración con SQLite
(también con dos procesos escribiendo a la vez en el mismo fichero), de validación contra los XSD (pain.001 y camt.053), de los adaptadores de
modelos contra un servidor HTTP local de pega (sin red ni clave), del servidor MCP (sus herramientas y el protocolo por
la entrada y salida estándar), de *view models*, de interfaz con Compose (sin pantalla) y de arquitectura. La cobertura
de líneas es del 99 % en dominio, aplicación, infraestructura y servidor MCP (regla: 95 %) y del 98 % en la interfaz (regla propia:
90 %). La integración continua (GitHub Actions) ejecuta `check` en cada *push* y, con cada etiqueta `v*`, construye y
comprueba los tres instaladores y los adjunta a la versión.

## Caso de estudio: hecho con un agente de IA

La importación y conciliación de camt.053 la construyó un agente de IA (Claude Code) con las reglas de David, y el
proceso entero está documentado en inglés en
[docs/case-study/camt053-with-agents.md](docs/case-study/camt053-with-agents.md): la especificación escrita antes del
código, el plan, los *commits* con pruebas primero y sus horas, lo que el agente hizo mal y cómo lo detectaron las
pruebas, la revisión automática por IA del *pull request* con un veredicto para cada hallazgo, y lo que quedó para la
revisión humana antes de fusionar.

## Hoja de ruta

Para los extractos bancarios: devoluciones de las que el banco descuenta una comisión, comparar el saldo final del
banco con el del libro, varios extractos por fichero y casar apuntes sin referencia de extremo a extremo. Además, pain.002 (informes de estado), pain.008 (adeudos directos SEPA) y, para el
asistente, guardar la clave en el llavero del sistema y responder preguntas sobre el libro con consultas de solo
lectura.

## Licencia

[MIT](LICENSE).
