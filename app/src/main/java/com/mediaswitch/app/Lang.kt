package com.mediaswitch.app

import java.util.Locale

object Lang {
    val codes: List<String> = listOf("ru", "en", "uk", "es", "de")
    val names: List<String> = listOf("Русский", "English", "Українська", "Español", "Deutsch")
    var idx: Int = 0

    fun apply(pref: String) {
        var c = pref
        if (c.isEmpty()) c = Locale.getDefault().language
        val i = codes.indexOf(c)
        idx = if (i >= 0) i else 1
    }
}

object Cfg {
    // 0 = совместимый (AAC), 1 = копировать если возможно, 2 = всегда стерео AAC
    var amode: Int = 0
}

fun tr(ru: String): String {
    if (Lang.idx == 0) return ru
    val a = DICT[ru] ?: return ru
    val k = Lang.idx - 1
    return if (k < a.size) a[k] else ru
}

fun tf(ru: String, vararg args: Any): String = String.format(Locale.US, tr(ru), *args)

// порядок переводов: en, uk, es, de
private val DICT: Map<String, Array<String>> = mapOf(
    "моно" to arrayOf("mono", "моно", "mono", "Mono"),
    "без названия" to arrayOf("untitled", "без назви", "sin título", "ohne Titel"),
    "Б|КБ|МБ|ГБ|ТБ" to arrayOf("B|KB|MB|GB|TB", "Б|КБ|МБ|ГБ|ТБ", "B|KB|MB|GB|TB", "B|KB|MB|GB|TB"),
    "MP4 · видео без перекодирования" to arrayOf("MP4 · video without re-encoding", "MP4 · відео без перекодування", "MP4 · vídeo sin recodificar", "MP4 · Video ohne Neukodierung"),
    "MKV · всё без перекодирования" to arrayOf("MKV · everything without re-encoding", "MKV · все без перекодування", "MKV · todo sin recodificar", "MKV · alles ohne Neukodierung"),
    "MOV · видео без перекодирования" to arrayOf("MOV · video without re-encoding", "MOV · відео без перекодування", "MOV · vídeo sin recodificar", "MOV · Video ohne Neukodierung"),
    "MOV · звук PCM без потерь (для монтажа)" to arrayOf("MOV · lossless PCM audio (for editing)", "MOV · звук PCM без втрат (для монтажу)", "MOV · audio PCM sin pérdidas (para edición)", "MOV · PCM-Ton verlustfrei (für den Schnitt)"),
    "AVI · видео без перекодирования" to arrayOf("AVI · video without re-encoding", "AVI · відео без перекодування", "AVI · vídeo sin recodificar", "AVI · Video ohne Neukodierung"),
    "TS · без перекодирования" to arrayOf("TS · without re-encoding", "TS · без перекодування", "TS · sin recodificar", "TS · ohne Neukodierung"),
    "MOV · ProRes 422 HQ (для монтажа, большой)" to arrayOf("MOV · ProRes 422 HQ (for editing, large)", "MOV · ProRes 422 HQ (для монтажу, великий)", "MOV · ProRes 422 HQ (para edición, grande)", "MOV · ProRes 422 HQ (für den Schnitt, groß)"),
    "Только звук · WAV" to arrayOf("Audio only · WAV", "Лише звук · WAV", "Solo audio · WAV", "Nur Ton · WAV"),
    "Только звук · FLAC" to arrayOf("Audio only · FLAC", "Лише звук · FLAC", "Solo audio · FLAC", "Nur Ton · FLAC"),
    "Только звук · M4A (AAC)" to arrayOf("Audio only · M4A (AAC)", "Лише звук · M4A (AAC)", "Solo audio · M4A (AAC)", "Nur Ton · M4A (AAC)"),
    "Конвертер" to arrayOf("Converter", "Конвертер", "Conversor", "Konverter"),
    "Журнал" to arrayOf("Log", "Журнал", "Registro", "Protokoll"),
    "Настройки" to arrayOf("Settings", "Налаштування", "Ajustes", "Einstellungen"),
    "+ Файлы" to arrayOf("+ Files", "+ Файли", "+ Archivos", "+ Dateien"),
    "Для всех файлов" to arrayOf("For all files", "Для всіх файлів", "Para todos los archivos", "Für alle Dateien"),
    "▶ Конвертировать" to arrayOf("▶ Convert", "▶ Конвертувати", "▶ Convertir", "▶ Konvertieren"),
    "■ Стоп" to arrayOf("■ Stop", "■ Стоп", "■ Parar", "■ Stopp"),
    "Очистить" to arrayOf("Clear", "Очистити", "Vaciar", "Leeren"),
    "Список пуст. Нажмите «+ Файлы» и выберите видео (MKV, MP4, MOV, AVI…)." to arrayOf("The list is empty. Tap “+ Files” and pick videos (MKV, MP4, MOV, AVI…).", "Список порожній. Натисніть «+ Файли» і виберіть відео (MKV, MP4, MOV, AVI…).", "La lista está vacía. Pulsa «+ Archivos» y elige vídeos (MKV, MP4, MOV, AVI…).", "Die Liste ist leer. Tippe auf „+ Dateien“ und wähle Videos (MKV, MP4, MOV, AVI…)."),
    "Файлов: %d   Исходники: %s   Итог ≈ %s (оценка)" to arrayOf("Files: %d   Sources: %s   Result ≈ %s (estimate)", "Файлів: %d   Вихідні: %s   Підсумок ≈ %s (оцінка)", "Archivos: %d   Originales: %s   Resultado ≈ %s (estimación)", "Dateien: %d   Quellen: %s   Ergebnis ≈ %s (Schätzung)"),
    "нет звука" to arrayOf("no audio", "немає звуку", "sin audio", "kein Ton"),
    "нет" to arrayOf("none", "немає", "no", "keine"),
    "все" to arrayOf("all", "усі", "todos", "alle"),
    "Звук: %s · Субтитры: %s" to arrayOf("Audio: %s · Subtitles: %s", "Звук: %s · Субтитри: %s", "Audio: %s · Subtítulos: %s", "Ton: %s · Untertitel: %s"),
    "Закрыть" to arrayOf("Close", "Закрити", "Cerrar", "Schließen"),
    "(в файле нет звука)" to arrayOf("(no audio in file)", "(у файлі немає звуку)", "(el archivo no tiene audio)", "(keine Tonspur in der Datei)"),
    "Без субтитров" to arrayOf("No subtitles", "Без субтитрів", "Sin subtítulos", "Keine Untertitel"),
    "Все подходящие (если формат позволяет)" to arrayOf("All compatible (if the format allows)", "Усі придатні (якщо формат дозволяє)", "Todos los compatibles (si el formato lo permite)", "Alle passenden (wenn das Format es erlaubt)"),
    "Звук: %s" to arrayOf("Audio: %s", "Звук: %s", "Audio: %s", "Ton: %s"),
    "Основная аудиодорожка" to arrayOf("Main audio track", "Основна аудіодоріжка", "Pista de audio principal", "Haupttonspur"),
    "Субтитры: %s" to arrayOf("Subtitles: %s", "Субтитри: %s", "Subtítulos: %s", "Untertitel: %s"),
    "Субтитры" to arrayOf("Subtitles", "Субтитри", "Subtítulos", "Untertitel"),
    "Формат: %s" to arrayOf("Format: %s", "Формат: %s", "Formato: %s", "Format: %s"),
    "Формат итога" to arrayOf("Output format", "Формат результату", "Formato de salida", "Ausgabeformat"),
    "Папка: %s" to arrayOf("Folder: %s", "Тека: %s", "Carpeta: %s", "Ordner: %s"),
    "Куда сохранить этот файл" to arrayOf("Where to save this file", "Куди зберегти цей файл", "Dónde guardar este archivo", "Wo diese Datei speichern"),
    "Кадр предпросмотра: %d%%" to arrayOf("Preview frame: %d%%", "Кадр попереднього перегляду: %d%%", "Fotograma de vista previa: %d%%", "Vorschaubild: %d%%"),
    "Позиция кадра" to arrayOf("Frame position", "Позиція кадру", "Posición del fotograma", "Bildposition"),
    "Показать ошибку" to arrayOf("Show error", "Показати помилку", "Mostrar error", "Fehler anzeigen"),
    "Ошибка конвертации" to arrayOf("Conversion error", "Помилка конвертації", "Error de conversión", "Konvertierungsfehler"),
    "Убрать из списка" to arrayOf("Remove from list", "Прибрати зі списку", "Quitar de la lista", "Aus Liste entfernen"),
    "как в настройках" to arrayOf("as in settings", "як у налаштуваннях", "como en ajustes", "wie in den Einstellungen"),
    "выбрана" to arrayOf("selected", "вибрано", "seleccionada", "gewählt"),
    "Как в настройках" to arrayOf("As in settings", "Як у налаштуваннях", "Como en ajustes", "Wie in den Einstellungen"),
    "Выбрать папку…" to arrayOf("Choose folder…", "Вибрати теку…", "Elegir carpeta…", "Ordner wählen…"),
    "Сначала добавьте файлы" to arrayOf("Add files first", "Спочатку додайте файли", "Primero añade archivos", "Füge zuerst Dateien hinzu"),
    "Для всех файлов (%d)" to arrayOf("For all files (%d)", "Для всіх файлів (%d)", "Para todos los archivos (%d)", "Für alle Dateien (%d)"),
    "Звук: автовыбор по слову «%s»" to arrayOf("Audio: auto-pick by word “%s”", "Звук: автовибір за словом «%s»", "Audio: elegir por palabra «%s»", "Ton: Auto-Wahl nach Wort „%s“"),
    "Субтитры: автовыбор по слову «%s»" to arrayOf("Subtitles: auto-pick by word “%s”", "Субтитри: автовибір за словом «%s»", "Subtítulos: elegir por palabra «%s»", "Untertitel: Auto-Wahl nach Wort „%s“"),
    "Звук: дорожка №…" to arrayOf("Audio: track no. …", "Звук: доріжка №…", "Audio: pista n.º …", "Ton: Spur Nr. …"),
    "Номер дорожки для всех" to arrayOf("Track number for all", "Номер доріжки для всіх", "Número de pista para todos", "Spurnummer für alle"),
    "Субтитры: все / без…" to arrayOf("Subtitles: all / none…", "Субтитри: усі / без…", "Subtítulos: todos / ninguno…", "Untertitel: alle / keine…"),
    "Субтитры для всех" to arrayOf("Subtitles for all", "Субтитри для всіх", "Subtítulos para todos", "Untertitel für alle"),
    "Все подходящие" to arrayOf("All compatible", "Усі придатні", "Todos los compatibles", "Alle passenden"),
    "Формат для всех…" to arrayOf("Format for all…", "Формат для всіх…", "Formato para todos…", "Format für alle…"),
    "Формат для всех файлов" to arrayOf("Format for all files", "Формат для всіх файлів", "Formato para todos los archivos", "Format für alle Dateien"),
    "Папка для всех…" to arrayOf("Folder for all…", "Тека для всіх…", "Carpeta para todos…", "Ordner für alle…"),
    "Куда сохранять все файлы" to arrayOf("Where to save all files", "Куди зберігати всі файли", "Dónde guardar todos los archivos", "Wo alle Dateien speichern"),
    "Изменить слово автовыбора (язык или название)" to arrayOf("Change auto-pick word (language or title)", "Змінити слово автовибору (мова або назва)", "Cambiar palabra de elección (idioma o título)", "Auto-Wahl-Wort ändern (Sprache oder Titel)"),
    "Найдено в %d из %d файлов" to arrayOf("Found in %d of %d files", "Знайдено у %d з %d файлів", "Encontrado en %d de %d archivos", "Gefunden in %d von %d Dateien"),
    "На устройстве нет выбора файлов. Установите файловый менеджер." to arrayOf("No file picker on this device. Install a file manager.", "На пристрої немає вибору файлів. Встановіть файловий менеджер.", "Este dispositivo no tiene selector de archivos. Instala un gestor de archivos.", "Auf diesem Gerät gibt es keine Dateiauswahl. Installiere einen Dateimanager."),
    "На устройстве нет выбора папок." to arrayOf("No folder picker on this device.", "На пристрої немає вибору тек.", "Este dispositivo no tiene selector de carpetas.", "Auf diesem Gerät gibt es keine Ordnerauswahl."),
    "Читаю файлы…" to arrayOf("Reading files…", "Читаю файли…", "Leyendo archivos…", "Lese Dateien…"),
    "Не удалось прочитать: %s" to arrayOf("Could not read: %s", "Не вдалося прочитати: %s", "No se pudo leer: %s", "Konnte nicht gelesen werden: %s"),
    "Идёт конвертация" to arrayOf("Conversion in progress", "Триває конвертація", "Conversión en curso", "Konvertierung läuft"),
    "Список пуст" to arrayOf("The list is empty", "Список порожній", "La lista está vacía", "Die Liste ist leer"),
    "Не удалось открыть исходный файл" to arrayOf("Could not open the source file", "Не вдалося відкрити вихідний файл", "No se pudo abrir el archivo original", "Quelldatei konnte nicht geöffnet werden"),
    "отменено" to arrayOf("cancelled", "скасовано", "cancelado", "abgebrochen"),
    "✔ готово" to arrayOf("✔ done", "✔ готово", "✔ listo", "✔ fertig"),
    "✔ готово (файл в папке приложения)" to arrayOf("✔ done (file in app folder)", "✔ готово (файл у теці застосунку)", "✔ listo (archivo en la carpeta de la app)", "✔ fertig (Datei im App-Ordner)"),
    "✖ ошибка" to arrayOf("✖ error", "✖ помилка", "✖ error", "✖ Fehler"),
    "Неизвестная ошибка FFmpeg" to arrayOf("Unknown FFmpeg error", "Невідома помилка FFmpeg", "Error desconocido de FFmpeg", "Unbekannter FFmpeg-Fehler"),
    "Готово" to arrayOf("Done", "Готово", "Listo", "Fertig"),
    "Остановлено" to arrayOf("Stopped", "Зупинено", "Detenido", "Gestoppt"),
    "Ошибок: %d. Нажмите на файл → «Показать ошибку»" to arrayOf("Errors: %d. Tap a file → “Show error”", "Помилок: %d. Натисніть на файл → «Показати помилку»", "Errores: %d. Pulsa un archivo → «Mostrar error»", "Fehler: %d. Datei antippen → „Fehler anzeigen“"),
    "Сессия %s" to arrayOf("Session %s", "Сесія %s", "Sesión %s", "Sitzung %s"),
    "Журнал пуст. Здесь появятся результаты конвертаций." to arrayOf("The log is empty. Conversion results will appear here.", "Журнал порожній. Тут з’являться результати конвертацій.", "El registro está vacío. Aquí aparecerán los resultados.", "Das Protokoll ist leer. Hier erscheinen die Ergebnisse."),
    "Удалить сессию" to arrayOf("Delete session", "Видалити сесію", "Eliminar sesión", "Sitzung löschen"),
    "Удалить сессию?" to arrayOf("Delete session?", "Видалити сесію?", "¿Eliminar sesión?", "Sitzung löschen?"),
    "Только записи" to arrayOf("Entries only", "Лише записи", "Solo entradas", "Nur Einträge"),
    "Записи и файлы" to arrayOf("Entries and files", "Записи та файли", "Entradas y archivos", "Einträge und Dateien"),
    "Отмена" to arrayOf("Cancel", "Скасувати", "Cancelar", "Abbrechen"),
    "Открыть файл" to arrayOf("Open file", "Відкрити файл", "Abrir archivo", "Datei öffnen"),
    "Открыть папку" to arrayOf("Open folder", "Відкрити теку", "Abrir carpeta", "Ordner öffnen"),
    "Копировать путь" to arrayOf("Copy path", "Копіювати шлях", "Copiar ruta", "Pfad kopieren"),
    "Удалить запись" to arrayOf("Delete entry", "Видалити запис", "Eliminar entrada", "Eintrag löschen"),
    "Удалить запись и файл" to arrayOf("Delete entry and file", "Видалити запис і файл", "Eliminar entrada y archivo", "Eintrag und Datei löschen"),
    "Файла нет (конвертация не удалась)" to arrayOf("No file (conversion failed)", "Файлу немає (конвертація не вдалася)", "No hay archivo (la conversión falló)", "Keine Datei (Konvertierung fehlgeschlagen)"),
    "Нет приложения для открытия. Путь: %s" to arrayOf("No app to open it. Path: %s", "Немає застосунку для відкриття. Шлях: %s", "No hay app para abrirlo. Ruta: %s", "Keine App zum Öffnen. Pfad: %s"),
    "Путь: %s" to arrayOf("Path: %s", "Шлях: %s", "Ruta: %s", "Pfad: %s"),
    "Путь скопирован" to arrayOf("Path copied", "Шлях скопійовано", "Ruta copiada", "Pfad kopiert"),
    "Не удалось открыть папку. Путь: %s (скопирован)" to arrayOf("Could not open the folder. Path: %s (copied)", "Не вдалося відкрити теку. Шлях: %s (скопійовано)", "No se pudo abrir la carpeta. Ruta: %s (copiada)", "Ordner konnte nicht geöffnet werden. Pfad: %s (kopiert)"),
    "Сохранять в: %s" to arrayOf("Save to: %s", "Зберігати в: %s", "Guardar en: %s", "Speichern in: %s"),
    "Тема оформления" to arrayOf("Theme", "Тема оформлення", "Tema", "Design"),
    "Полночь" to arrayOf("Midnight", "Північ", "Medianoche", "Mitternacht"),
    "Светлая" to arrayOf("Light", "Світла", "Clara", "Hell"),
    "Лес" to arrayOf("Forest", "Ліс", "Bosque", "Wald"),
    "Закат" to arrayOf("Sunset", "Захід", "Atardecer", "Sonnenuntergang"),
    "Графит" to arrayOf("Graphite", "Графіт", "Grafito", "Graphit"),
    "Акцентный цвет" to arrayOf("Accent color", "Колір акценту", "Color de acento", "Akzentfarbe"),
    "Палитра…" to arrayOf("Palette…", "Палітра…", "Paleta…", "Palette…"),
    "Цвет из темы" to arrayOf("Theme color", "Колір теми", "Color del tema", "Themenfarbe"),
    "Цвет фона" to arrayOf("Background color", "Колір тла", "Color de fondo", "Hintergrundfarbe"),
    "Размер интерфейса" to arrayOf("Interface size", "Розмір інтерфейсу", "Tamaño de la interfaz", "Oberflächengröße"),
    "Мелкий" to arrayOf("Small", "Дрібний", "Pequeño", "Klein"),
    "Обычный" to arrayOf("Normal", "Звичайний", "Normal", "Normal"),
    "Крупный" to arrayOf("Large", "Великий", "Grande", "Groß"),
    "Для ТВ" to arrayOf("For TV", "Для ТБ", "Para TV", "Für TV"),
    "Скругление углов" to arrayOf("Corner radius", "Заокруглення кутів", "Redondeo de esquinas", "Eckenradius"),
    "Звук в результате" to arrayOf("Audio in the result", "Звук у результаті", "Audio en el resultado", "Ton im Ergebnis"),
    "Авто: совместимый (AAC)" to arrayOf("Auto: compatible (AAC)", "Авто: сумісний (AAC)", "Auto: compatible (AAC)", "Auto: kompatibel (AAC)"),
    "Копировать, если возможно" to arrayOf("Copy if possible", "Копіювати, якщо можливо", "Copiar si es posible", "Kopieren, wenn möglich"),
    "Всегда стерео AAC" to arrayOf("Always stereo AAC", "Завжди стерео AAC", "Siempre AAC estéreo", "Immer Stereo-AAC"),
    "Если в результате нет звука: выберите «Всегда стерео AAC»." to arrayOf("No sound in the result? Choose “Always stereo AAC”.", "Немає звуку в результаті? Оберіть «Завжди стерео AAC».", "¿Sin sonido en el resultado? Elige «Siempre AAC estéreo».", "Kein Ton im Ergebnis? Wähle „Immer Stereo-AAC“."),
    "Папка для готовых файлов" to arrayOf("Output folder", "Тека для готових файлів", "Carpeta de salida", "Ausgabeordner"),
    "Сейчас: %s" to arrayOf("Now: %s", "Зараз: %s", "Ahora: %s", "Aktuell: %s"),
    "Папка приложения" to arrayOf("App folder", "Тека застосунку", "Carpeta de la app", "App-Ordner"),
    "Язык" to arrayOf("Language", "Мова", "Idioma", "Sprache"),
    "Авто (язык системы)" to arrayOf("Auto (system language)", "Авто (мова системи)", "Auto (idioma del sistema)", "Auto (Systemsprache)"),
    "О программе" to arrayOf("About", "Про програму", "Acerca de", "Über"),
    "движок FFmpeg подключён" to arrayOf("FFmpeg engine loaded", "рушій FFmpeg підключено", "motor FFmpeg cargado", "FFmpeg-Engine geladen"),
    "ВНИМАНИЕ: движок FFmpeg не найден" to arrayOf("WARNING: FFmpeg engine not found", "УВАГА: рушій FFmpeg не знайдено", "AVISO: motor FFmpeg no encontrado", "ACHTUNG: FFmpeg-Engine nicht gefunden"),
    "Пульт: стрелки и OK. Геймпад: A — нажать, Y — добавить файлы, Start — конвертировать, L1/R1 — вкладки." to arrayOf("Remote: arrows and OK. Gamepad: A — press, Y — add files, Start — convert, L1/R1 — tabs.", "Пульт: стрілки та OK. Геймпад: A — натиснути, Y — додати файли, Start — конвертувати, L1/R1 — вкладки.", "Mando: flechas y OK. Gamepad: A — pulsar, Y — añadir archivos, Start — convertir, L1/R1 — pestañas.", "Fernbedienung: Pfeile und OK. Gamepad: A — drücken, Y — Dateien hinzufügen, Start — konvertieren, L1/R1 — Tabs."),
    "Выбор цвета" to arrayOf("Pick a color", "Вибір кольору", "Elegir color", "Farbe wählen"),
    "Оттенок" to arrayOf("Hue", "Відтінок", "Tono", "Farbton"),
    "Насыщенность" to arrayOf("Saturation", "Насиченість", "Saturación", "Sättigung"),
    "Яркость" to arrayOf("Brightness", "Яскравість", "Brillo", "Helligkeit"),
    "Применить" to arrayOf("Apply", "Застосувати", "Aplicar", "Anwenden"),
    "Обрезка: %s" to arrayOf("Trim: %s", "Обрізка: %s", "Recorte: %s", "Kürzen: %s"),
    "весь файл" to arrayOf("whole file", "весь файл", "archivo completo", "ganze Datei"),
    "конец" to arrayOf("end", "кінець", "final", "Ende"),
    "Начало (сек или ч:мм:сс)" to arrayOf("Start (sec or h:mm:ss)", "Початок (сек або г:хх:сс)", "Inicio (seg o h:mm:ss)", "Start (Sek. oder h:mm:ss)"),
    "Конец (пусто = до конца)" to arrayOf("End (empty = to the end)", "Кінець (порожньо = до кінця)", "Final (vacío = hasta el final)", "Ende (leer = bis zum Ende)"),
    "Неверное время" to arrayOf("Invalid time", "Невірний час", "Hora no válida", "Ungültige Zeit"),
    "По умолчанию" to arrayOf("Default", "За замовчуванням", "Predeterminada", "Standard")
)
