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
  nuestros libros y al rechazarla se anula la reserva.
- **Idempotencia**: crear una transferencia lleva una clave que el formulario conserva hasta que la transferencia
  existe; repetir el envío o reintentarlo tras un fallo nunca crea una segunda.
- **Exportación pain.001.001.09**, validada contra el XSD oficial y guardada en la misma transacción que marca las
  transferencias como enviadas; el fichero se entrega después en la carpeta elegida, se puede volver a entregar con el
  mismo identificador de mensaje y nunca sobrescribe otro fichero.
- **Reglas SEPA**: juego de caracteres y longitudes SEPA; las transferencias con un banco de fuera del Espacio
  Económico Europeo exigen la dirección postal estructurada de las partes (Reglamento UE 2023/1113).
- **Registro de auditoría** de cada orden (quién, cuándo, qué y con qué resultado, también las rechazadas y las que
  fallan), con filtro y exportación a CSV.
- **Interfaz** Material 3 en claro y oscuro; los errores se muestran como mensajes, nunca como trazas, y el trabajo
  con la base de datos va en un hilo aparte para que la ventana no se congele.

## Arquitectura

Hexagonal, con un módulo de Gradle por capa: `domain` (sin dependencias), `application` (casos de uso, consultas y
puertos), `infrastructure:persistence` (SQLite con JDBC y Flyway), `infrastructure:iso20022` (pain.001 y su XSD),
`app` (pantallas Compose, *view models* y la composición de los adaptadores) y `architecture-tests` (las reglas de
arquitectura como pruebas con Konsist). Las decisiones están en [docs/adr](docs/adr) y el vocabulario del dominio, en
el [glosario](docs/GLOSSARY.md).

## Compilar, probar y empaquetar

```shell
./gradlew check                            # pruebas, pruebas de interfaz, detekt, ktlint, cobertura y arquitectura
./gradlew renderScreenshots                # capturas del README a partir de las pantallas reales
./gradlew packageDistributionForCurrentOS  # instalador del sistema actual (msi, dmg o deb)
```

`check` ejecuta 347 pruebas: unitarias y de propiedades (kotest-property), de casos de uso, de integración con SQLite,
de validación contra el XSD, de *view models*, de interfaz con Compose (sin pantalla) y de arquitectura. La cobertura
de líneas es del 99 % en dominio, aplicación e infraestructura (regla: 95 %) y del 98 % en la interfaz (regla propia:
90 %). La integración continua (GitHub Actions) ejecuta `check` en cada *push* y, con cada etiqueta `v*`, construye y
comprueba los tres instaladores y los adjunta a la versión.

## Hoja de ruta

camt.053 (extractos y conciliación), pain.002 (informes de estado), pain.008 (adeudos directos SEPA) y, en la fase 3,
funciones opcionales de asistente con IA que lean el libro sin modificarlo nunca por su cuenta, sin atarse a ningún
proveedor: el usuario elige el modelo (en la nube o local) y la aplicación funciona entera sin ninguno.

## Licencia

[MIT](LICENSE).
