# Llama llama

**Yo contesto, bro.**

App gratuita para Android que contesta por ti los números que no tienes guardados, pregunta quién llama y para qué, y te lo muestra escrito. Tú decides si contestas.

Desarrollada por [Opters](https://opters.com.mx).

**[Descargar la app](https://github.com/OptersIA/llama-llama/releases/latest)** · Android 14 o posterior · sin root · sin anuncios

| Filtra lo que no conoces | Lees quién es y decides | Queda anotado |
| :---: | :---: | :---: |
| <img src="capturas/inicio.png" width="250" alt="Pantalla principal con el filtro encendido y la lista de quién llamó"> | <img src="capturas/filtrando.png" width="250" alt="Tarjeta durante la llamada con lo que dijo la persona y los botones Rechazar y Contestar yo"> | <img src="capturas/llamada-anotada.png" width="250" alt="Detalle de una llamada filtrada con el motivo y la conversación"> |

Cuando rechazas, o cuando el filtro cuelga por ti:

<img src="capturas/llama-maste.png" width="420" alt="Aviso Llama maste: colgué y anoté lo que dijo">

<sub>Los números y mensajes de las capturas son inventados.</sub>

## Por qué existe

Esta app nace del acoso constante de llamadas de extorsión y fraude en México, y de la filtración de datos por parte del gobierno mexicano. Nos pidieron registrar nuestro número y nuestros datos terminaron en manos de quien nos llama para estafarnos.

Llama llama es una barrera para ayudarnos a protegernos un poco como ciudadanos. No detiene a un extorsionador ni sustituye una denuncia: evita que tengas que contestarle.

Si te están extorsionando, cuelga y llama al **089** (denuncia anónima) o al **911** (emergencia).

## Hay teléfonos que ya lo traen

Si el tuyo es uno de estos, quizá no necesitas Llama llama. Revisado para **México** en diciembre de 2026:

| Teléfono | ¿Lo trae en México? |
| --- | --- |
| Samsung Galaxy S26 | Sí, con One UI 8.5. [Samsung México](https://www.samsung.com/mx/campaign/ecosystem/mobile/galaxy-s26/call-filter/) lo anuncia solo para esa serie. |
| iPhone 11 o posterior con iOS 26 | Todo indica que sí. [Apple Latinoamérica](https://support.apple.com/es-lamr/111106) explica cómo activarlo y varios medios lo listan en español de México; no encontramos una lista oficial de Apple por país. |
| Google Pixel | No. México no está en la [lista de países de Google](https://support.google.com/phoneapp/answer/9118387?hl=es-419). |
| Xiaomi, Motorola, Honor, OPPO y otros | No encontramos que contesten por ti en México. Varios sí bloquean spam conocido, que es otra cosa. |

En nuestro equipo no venía, por eso la desarrollamos.

## Qué hace

- **Contesta los números que no conoces.** Las llamadas de tus contactos nunca se tocan.
- **Pregunta nombre y motivo** y lo pasa a texto mientras la persona habla.
- **Escucha una sola vez.** Cuando la persona termina de hablar, deja de escribir y tienes 25 segundos para decidir.
- **Tu micrófono queda apagado** hasta que tocas "Contestar yo".
- **Si no decides,** se despide, cuelga y anota lo que dijo la persona, aunque siga hablando.
- **Puede no sonar.** En Ajustes, "Cuánto suena antes" → "Nada": los desconocidos ya no suenan y tu teléfono vibra una sola vez cuando la persona dice quién es.
- **Avisa cuando hay versión nueva:** una sola notificación por versión, sin sonido ni vibración.
- **No usa IA.** Puedes activar Gemini para que converse con quien llama, con tu propia clave. Es opcional.

| Al entrar una llamada | Ajustes | Primera vez |
| :---: | :---: | :---: |
| <img src="capturas/llamando.png" width="250" alt="Tarjeta de una llamada entrante con Filtrar llamada, Rechazar y Contestar yo"> | <img src="capturas/ajustes.png" width="250" alt="Ajustes del saludo y de cuánto suena antes"> | <img src="capturas/primeros-pasos.png" width="250" alt="Los tres pasos de la primera vez"> |

## En qué equipos se probó

| Equipo | Cómo | Resultado |
| --- | --- | --- |
| **POCO X8 Pro Max**, Android 17, HyperOS global | Teléfono real, con llamadas reales | **Funciona:** contesta, pasa a texto, anota, rechaza y calla a los desconocidos. |
| Android 17 | Simulador | Pasó todas las pruebas de llamadas y de silencio. |
| Android 15 | Simulador | Pasó todas las pruebas de llamadas y de silencio. |
| Android 16 | Simulador | Parcial. Contestó y calló a desconocidos, pero el simulador fue muy lento y algunas pruebas fallaron o no se pudieron confirmar. |
| Android 14 | Simulador | Parcial. Las llamadas funcionan; falta confirmar que se pueda activar "Nada" desde Ajustes. |

Lo que **no** se ha probado:

- Ningún otro teléfono real. Samsung, Motorola, Honor, OnePlus, OPPO, realme, Pixel y otros Xiaomi están sin probar, y cada marca cambia Android a su manera.
- En un Samsung Galaxy A17 con One UI 9, el Bloqueador automático apagaba la Depuración inalámbrica y [hubo que apagarlo](#en-samsung). Falta confirmar que filtre una llamada real.
- En un OnePlus 12 [no se pudo vincular](https://github.com/OptersIA/llama-llama/issues/1) con la 1.7.0. La 1.8.0 ya dice qué opción encender; falta confirmar que funcione.
- Con una llamada real, lo nuevo de la 1.8.0 (que escuche una sola vez) y de la 1.8.3 (que note si se cortó la conexión): se revisó con llamadas simuladas.
- Los primeros pasos actuales de principio a fin en un teléfono recién configurado.
- El simulador no trae voz real en la llamada: ahí se revisó que conteste, calle y suene, no la calidad del texto.
- Android 13 y anteriores no son compatibles.

¿La probaste en otro equipo? [Cuéntanos](https://github.com/OptersIA/llama-llama/issues/new) marca, modelo, versión de Android y qué pasó. Quita antes cualquier número o nombre.

## Instalar

1. Descarga el archivo `.apk` de la [última versión](https://github.com/OptersIA/llama-llama/releases/latest) y ábrelo. Android pedirá permiso para instalar apps de esa fuente. En Samsung, [apaga antes el Bloqueador automático](#en-samsung).
2. Toca **Empezar**. La app te lleva por tres pasos:
   - **Permisos:** contactos, teléfono, micrófono y notificaciones.
   - **Vincular con tu teléfono:** usa la Depuración inalámbrica de las Opciones para desarrolladores. Se hace una vez y necesita Wi-Fi. Si Android pregunta por tu red, marca "Permitir siempre en esta red". En Xiaomi también hace falta "Depuración USB (Ajustes de seguridad)"; en OnePlus, OPPO y realme, [una opción más](#en-oneplus-oppo-y-realme).
   - **Probar voz a texto:** empieza sola.
3. Pide a alguien que no tengas guardado que te llame.

Para actualizar, instala la versión nueva encima. No pierdes nada.

Si reinicias el teléfono o se corta la conexión, se reconecta sola en una red Wi-Fi con "Permitir siempre en esta red". En otra red te avisa y se reconecta cuando tocas **Reconectar**. Mientras tanto, las llamadas suenan normal. Si Android tenía cerrada la app cuando se cortó, lo nota al terminar la siguiente llamada.

No está en Play Store: Android no da a las apps comunes el audio de las llamadas, y la forma de conseguirlo no encaja en las reglas de la tienda. Descárgala solo de este repositorio.

### En Samsung

Samsung trae un **Bloqueador automático** que no deja instalar apps de fuera de sus tiendas y apaga la Depuración inalámbrica. La app no funciona con él encendido.

1. En Ajustes, entra a **Seguridad y privacidad** → **Bloqueador automático**. En One UI 9 está dentro de **Ajustes de seguridad adicionales**.
2. Apaga **Activar automáticamente**. Si se queda encendido, el bloqueador [regresa solo a los 30 minutos](https://galaxystore.samsung.com/detail/com.samsung.android.rampart). No todas las versiones lo traen.
3. Apaga el **Bloqueador automático** y déjalo así.

Es una protección contra apps y comandos desconocidos. Mientras esté apagada, instala solo lo que conozcas. Si la vuelves a encender, la app te avisa que se cortó la conexión.

### En OnePlus, OPPO y realme

Estos teléfonos no dejan que la app reciba sus permisos hasta que enciendes una opción para desarrolladores. La app te lleva ahí.

- Se llama **Disable system optimization**. En versiones anteriores, **Disable permission monitoring** o "Desactivar supervisión de permisos".
- Está casi hasta el final de la lista. Puede no aparecer si el teléfono no está en inglés: ponlo en inglés, enciéndela y regresa a español. Se queda encendida.
- Con ella encendida, algunas pantallas de Ajustes pueden verse distintas.

## Antes de instalarla

- **Depuración encendida.** La app deja activa la Depuración USB para funcionar. Con ella encendida, no aceptes la ventana "¿Permitir depuración USB?" en computadoras que no sean tuyas. "Desconectar de tu teléfono" detiene la conexión. La inalámbrica solo se enciende para conectarse y se apaga enseguida.
- **Filtro de spam.** Con "Nada", Llama llama ocupa el lugar del filtro de spam de tu app Teléfono. Al elegir otro tiempo se lo devuelve.
- **Llamadas importantes.** Un hospital, la escuela o el banco también pueden ser un número desconocido. Guarda los que te importan.
- **No es infalible.** El texto puede salir mal, una grabación que habla también cuenta como alguien que habló y, si la persona hace una pausa larga antes de decir el motivo, ya no se escribe.
- Se entrega sin garantía. Pensada para números de México (+52) y voz en español.

## Privacidad

- Opters no recibe nada: no hay cuentas, servidores propios, anuncios ni estadísticas.
- Una vez al día, la app pregunta a GitHub cuál es la última versión. No manda nada de tu teléfono ni de tus llamadas; GitHub solo ve tu dirección IP, como cualquier página.
- Lo que dijo cada persona se guarda solo en tu teléfono y lo puedes borrar.
- Grabar las llamadas viene apagado.
- El texto lo escribe el reconocedor de voz de tu teléfono. Según el equipo, puede usar internet; Ajustes lo indica.
- Si activas Gemini, la voz de la llamada se envía a Google con tu clave.

## Compilar

Java 17 o posterior y el SDK 36 de Android:

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

**Cómo oye la llamada.** Android solo deja usar el audio de una llamada a la identidad "shell". `AdbLink` se conecta a la Depuración inalámbrica del mismo teléfono, arranca `Helper` desde el paquete de la app y la vuelve a apagar: encendida, Android 17 pregunta cada vez que el teléfono entra a una red sin permiso. `KnownWifi` recuerda en qué redes ya no pregunta. `Helper` entrega el audio por `LinkProvider`, sigue vivo sin Wi-Fi y termina al desinstalar la app.

## Licencia

Código bajo [Apache 2.0](LICENSE). Puedes usarlo, cambiarlo y repartirlo, también en productos comerciales, si conservas la licencia y el archivo [NOTICE](NOTICE), que menciona a **Opters · [opters.com.mx](https://opters.com.mx)**, e indicas qué cambiaste.

El nombre "Llama llama", el nombre "Opters" y el búho no entran en la licencia: si publicas tu versión, usa otro nombre y otra imagen.

Parte de [phone-receptionist](https://github.com/ZhizhenS/phone-receptionist) (MIT) e incluye código de OpenLine (MIT), libadb-android (Apache 2.0) y spake2-java (LGPL 3.0). El detalle está en [NOTICE](NOTICE) y [ORIGEN.md](app/src/adb/ORIGEN.md); los textos, en [licencias](app/src/main/assets/licencias).

---

Hecho en México por [Opters](https://opters.com.mx).
