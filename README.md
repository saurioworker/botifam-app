<img src="imagenes/icono.png" width="96" height="96" alt="BotiFam">

# BotiFam

[Español](#español) · [English](#english)

---

## Español

BotiFam es una aplicación Android para organizar y recordar la medicación de una familia: quién debe tomar qué, cuánto y cuándo; qué tomas se hicieron o se omitieron; y cuándo hay que reponer o retirar un envase.

<p>
  <img src="imagenes/es-hoy.png" width="250" alt="Pantalla Hoy con las tomas del día">
  <img src="imagenes/es-alarma.png" width="250" alt="Pantalla de alarma de toma">
  <img src="imagenes/es-tratamientos.png" width="250" alt="Lista de tratamientos">
</p>

*Capturas con datos inventados.*

> **Aviso.** BotiFam no es un producto sanitario. No diagnostica ni recomienda tratamientos, y no sustituye las indicaciones del médico o del farmacéutico. Un recordatorio no garantiza la toma: el móvil puede retrasarlo, silenciarlo o no mostrarlo.

### Funciones

- Grupo familiar con uno o más miembros.
- Botiquín: medicamentos con varios envases, cada uno con su cantidad y su caducidad. Primero se gasta el envase que caduca antes.
- Tratamientos con pautas por horas diarias, por días de la semana, por intervalo o por ciclo de días. Se pueden modificar, suspender, reanudar, finalizar y eliminar.
- Hoy: las tomas del día de toda la familia, para registrarlas, omitirlas, posponerlas o corregirlas.
- Existencias, reposición y avisos de stock bajo y de caducidad próxima.
- Recordatorios locales y alarma de toma opcional, que suena como un despertador.
- Historial que puedes limpiar cuando quieras.
- Ocho idiomas (español, gallego, euskera, catalán, inglés, francés, alemán y portugués), tema claro u oscuro y tamaño de letra ajustable.

**Privacidad.** Los datos se guardan solo en el móvil. La app no tiene cuenta, servidor, anuncios ni analítica, y no pide permiso de Internet. Política de privacidad: https://saurioworker.github.io/botifam-privacidad/

### Primeros pasos

1. **Crea tu grupo.** Al abrir la app por primera vez, escribe un nombre para la familia y el nombre o alias del primer miembro, que puedes ser tú. Con un solo miembro la app funciona igual.
2. **Llena el botiquín.** En **Botiquín**, pulsa **Nuevo medicamento** e indica su nombre, la unidad en que se cuenta (comprimido, ml, gota…) y, si quieres, la concentración (por ejemplo, 400 mg). Al guardarlo, la app te pide el primer envase: cuántas unidades tiene y cuándo caduca. Puedes añadir más envases después con **Añadir envase**.
3. **Crea los tratamientos.** En **Tratamientos**, pulsa **Nuevo tratamiento**, elige para quién es y qué medicamento toma, y define la pauta: horas, dosis de cada toma, días e inicio. A partir de ahí, las tomas aparecen en **Hoy** y la app te las recuerda.

¿El tratamiento es para alguien que aún no está en el grupo? Añádelo desde **Más › Miembros › Nuevo miembro**.

### Instalación

Necesitas Android 8.0 o superior.

1. En la página [Releases](https://github.com/saurioworker/botifam-app/releases), descarga `BotiFam-<versión>.apk` y `BotiFam-<versión>.apk.sha256`.
2. Comprueba el SHA-256 (ver abajo).
3. Abre el APK en el móvil. Android te pedirá que permitas instalar apps desde la aplicación con la que lo abres (navegador o gestor de archivos).

**Actualizar.** La app no avisa de las versiones nuevas: consulta la página Releases de vez en cuando. Instala el APK nuevo encima del anterior y los datos se conservan. No desinstales la app antes, porque se borrarían los datos.

### Comprobar el SHA-256

El archivo `.sha256` contiene la huella del APK. Si no coincide, no lo instales.

```bash
sha256sum -c BotiFam-<versión>.apk.sha256          # Linux
shasum -a 256 -c BotiFam-<versión>.apk.sha256      # macOS
certutil -hashfile BotiFam-<versión>.apk SHA256    # Windows: compara el resultado con el archivo .sha256
```

### Compilar

Necesitas JDK 25 y el SDK de Android con la API 37.

```bash
./gradlew :androidApp:assembleDebug      # APK de depuración
./gradlew jvmTest                        # tests
./gradlew :androidApp:assembleRelease    # APK de publicación, sin firmar
```

La integración continua ejecuta además la verificación de esquemas y migraciones y Lint: ver [`.github/workflows/ci.yml`](.github/workflows/ci.yml). Un APK compilado por ti lleva otra firma, así que no se instala encima de la versión publicada: desinstala antes la app (se borran sus datos).

### Contribuciones

Las issues son bienvenidas: errores, dudas y sugerencias. Por ahora no se aceptan pull requests ni contribuciones de código.

**No incluyas datos de salud en las issues**, ni tuyos ni de otras personas: nombres de medicamentos reales, pautas, miembros o capturas con datos reales. Las issues son públicas. Si necesitas una captura, usa datos inventados.

### Licencia

Copyright © 2026 saurioworker.

BotiFam es software libre: puedes redistribuirlo y modificarlo según los términos de la Licencia Pública General de GNU publicada por la Free Software Foundation, versión 3 o (a tu elección) cualquier versión posterior (`GPL-3.0-or-later`).

Se distribuye con la esperanza de que sea útil, pero **sin ninguna garantía**, ni siquiera la garantía implícita de comerciabilidad o de idoneidad para un fin determinado. El texto completo está en [`LICENSE`](LICENSE).

Los componentes de terceros conservan sus licencias. La lista está en «Acerca de BotiFam», dentro de la app.

---

## English

BotiFam is an Android app to organise and remember a family's medication: who has to take what, how much and when; which doses were taken or skipped; and when a pack needs to be restocked or thrown away.

<p>
  <img src="imagenes/en-hoy.png" width="250" alt="Today screen with the day's doses">
  <img src="imagenes/en-alarma.png" width="250" alt="Dose alarm screen">
  <img src="imagenes/en-tratamientos.png" width="250" alt="Treatment list">
</p>

*Screenshots with made-up data.*

> **Notice.** BotiFam is not a medical device. It does not diagnose or recommend treatments, and it does not replace the instructions of your doctor or pharmacist. A reminder does not guarantee that a dose is taken: the phone may delay it, silence it or not show it.

### Features

- A family group with one or more members.
- Medicine cabinet: medicines with several packs, each with its own quantity and expiry date. The pack that expires first is used first.
- Treatments with daily times, days of the week, intervals or cycles of days. They can be edited, paused, resumed, finished and deleted.
- Today: the whole family's doses for the day, to record, skip, snooze or correct them.
- Stock, restocking, and low-stock and expiry alerts.
- Local reminders and an optional dose alarm that rings like an alarm clock.
- A history you can clear whenever you want.
- Eight languages (Spanish, Galician, Basque, Catalan, English, French, German and Portuguese), light or dark theme and adjustable text size.

**Privacy.** Data is stored only on the phone. The app has no account, server, ads or analytics, and it does not request Internet access. Privacy policy: https://saurioworker.github.io/botifam-privacidad/

### Getting started

1. **Create your group.** The first time you open the app, enter a name for the family and the name or nickname of the first member, which can be you. The app works just as well with a single member.
2. **Fill the medicine cabinet.** In **Medicines**, tap **New medicine** and enter its name, the unit it is counted in (tablet, ml, drop…) and, if you like, its strength (for example, 400 mg). When you save it, the app asks for the first pack: how many units it holds and when it expires. You can add more packs later with **Add pack**.
3. **Create the treatments.** In **Treatments**, tap **New treatment**, choose who it is for and which medicine they take, and set the schedule: times, dose for each intake, days and start date. From then on, the doses appear in **Today** and the app reminds you of them.

Is the treatment for someone who is not in the group yet? Add them from **More › Members › New member**.

### Installation

You need Android 8.0 or later.

1. On the [Releases](https://github.com/saurioworker/botifam-app/releases) page, download `BotiFam-<version>.apk` and `BotiFam-<version>.apk.sha256`.
2. Check the SHA-256 (see below).
3. Open the APK on the phone. Android will ask you to allow installing apps from the app you open it with (browser or file manager).

**Updating.** The app does not notify you of new versions: check the Releases page from time to time. Install the new APK over the old one and your data is kept. Do not uninstall the app first, or your data will be deleted.

### Checking the SHA-256

The `.sha256` file contains the APK's checksum. If it does not match, do not install the APK.

```bash
sha256sum -c BotiFam-<version>.apk.sha256          # Linux
shasum -a 256 -c BotiFam-<version>.apk.sha256      # macOS
certutil -hashfile BotiFam-<version>.apk SHA256    # Windows: compare the result with the .sha256 file
```

### Building

You need JDK 25 and the Android SDK with API 37.

```bash
./gradlew :androidApp:assembleDebug      # debug APK
./gradlew jvmTest                        # tests
./gradlew :androidApp:assembleRelease    # unsigned release APK
```

Continuous integration also runs the schema and migration checks and Lint: see [`.github/workflows/ci.yml`](.github/workflows/ci.yml). An APK you build yourself has a different signature, so it cannot be installed over the published version: uninstall the app first (its data will be deleted).

### Contributing

Issues are welcome: bugs, questions and suggestions. Pull requests and code contributions are not accepted for now.

**Do not include health data in issues**, yours or anyone else's: real medicine names, dosing schedules, members or screenshots with real data. Issues are public. If you need a screenshot, use made-up data.

### Licence

Copyright © 2026 saurioworker.

BotiFam is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version (`GPL-3.0-or-later`).

It is distributed in the hope that it will be useful, but **without any warranty**; without even the implied warranty of merchantability or fitness for a particular purpose. The full text is in [`LICENSE`](LICENSE).

Third-party components keep their own licences. The list is in "About BotiFam", inside the app.
