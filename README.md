# עוזר תקלות: שלב 1 + מעבדות

שולחים לוג של שגיאה, ומקבלים סיבה, חומרה, תיקון מוצע ובדיקות להמשך.
הפרויקט רץ על המחשב שלך. הלוגים בתיקייה `samples` מומצאים.

## מה צריך

- Java 21 ומעלה (`java -version`)
- IntelliJ או טרמינל. את Maven הפרויקט מוריד לבד דרך `mvnw`.

## הרצה: בוחרים אפשרות אחת

### אפשרות א: מודל מקומי (Ollama), בלי מפתח ובלי תשלום

1. מתקינים את Ollama מהאתר ollama.com.
2. מורידים שני מודלים: `ollama pull llama3.2` ו-`ollama pull nomic-embed-text`
3. מריצים:
   - Mac / Linux: `sh mvnw spring-boot:run -Dspring-boot.run.profiles=local`
   - Windows PowerShell: `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"`
   - IntelliJ: מגדירים Active profiles = `local` ומריצים את `IncidentAssistantApplication`

### אפשרות ב: OpenAI, בתשלום לפי שימוש

1. יוצרים מפתח ב-platform.openai.com וקובעים מגבלת הוצאה.
2. מגדירים את המפתח בטרמינל, לא בקוד:
   - Mac / Linux: `export OPENAI_API_KEY=...`
   - Windows PowerShell: `$env:OPENAI_API_KEY="..."`
3. מריצים מאותו טרמינל: `sh mvnw spring-boot:run` או `.\mvnw.cmd spring-boot:run`

פותחים בדפדפן: http://localhost:8080

## איך זה מתחבר

1. `index.html` שולח את הלוג ל-`POST /diagnose`.
2. `DiagnosisController` בודק את הקלט.
3. `DiagnosisService` בונה את הפרומפט: חוקים קבועים (system) ולוג (user).
4. `ChatClient` של Spring AI שולח בקשת HTTP למודל. הכתובת והמודל מגיעים מ-`application.yml`.
5. המודל מחזיר JSON, ו-Spring AI הופך אותו ל-`ErrorDiagnosis`.
6. `DiagnosisResult` מוסיף כמה טוקנים וכמה זמן זה לקח.

## תרגיל

1. שלח את אותו לוג חמש פעמים עם temperature 0, ואז חמש פעמים עם 1. השווה את `rootCause`.
2. שלח את `samples/unclear.log`. האם המודל אומר "unknown", או מנחש?
3. הוסף ל-`ErrorDiagnosis` שדה `String analysis`, **ראשון** לפני `rootCause`, והרץ שוב את ה-NullPointerException. מה קרה ל-"unknown"?

## בעיות נפוצות

- שגיאת 500 ו-401 בלוג: המפתח של OpenAI חסר או שגוי.
- Connection refused: Ollama לא רץ.
- model not found: צריך להריץ `ollama pull llama3.2`.

## בדיקות

`sh mvnw test`: רץ מול מודל מדומה, בלי מפתח ובלי עלות.

## המעבדות: http://localhost:8080/lab.html

הקוד בחבילה `com.example.incident.lab`. כל מעבדה היא קובץ אחד קצר.

| מעבדה | קובץ | מה לומדים |
| --- | --- | --- |
| 1 | `PromptLab` | zero-shot, few-shot ו-chain of thought, עם מדידת דיוק |
| 2 | `DevTaskLab` | פרומפטים לטסטים, אבטחה, SQL ו-DevOps, עם streaming |
| 3 | `ToolLab`, `IncidentTools` | המודל מפעיל מתודות Java |
| 4 | `EmbeddingLab` | משפטים הופכים למספרים, והבסיס ל-RAG |
| 5 | `SelfCritiqueLab` | טיוטה, ביקורת ותיקון בשלוש קריאות |
| 6 | `SettingsLab` | temperature, top P, penalties ו-max tokens |

ב-`DiagnosisService` נוסף `ENABLE_NATIVE_STRUCTURED_OUTPUT`: המודל חייב לכתוב לפי מבנה ה-record.
