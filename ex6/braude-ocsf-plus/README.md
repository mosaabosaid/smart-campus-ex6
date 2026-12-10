# Braude OCSF+ Communication Framework (`braude-ocsf-plus`)
**קורס 61756 — שיטות הנדסיות לפיתוח מערכות תוכנה | מכללת בראודה להנדסה, כרמיאל**

## מהו `braude-ocsf-plus`?
שכבת תקשורת עצמאית, גנרית ונקייה לשימוש חוזר בכל פרויקט Client-Server בקורס (בתרגולים 5–8 ובפרויקטון).
החבילה אינה תלויה בשום דומיין עסקי, מסד נתונים או ממשק גרפי, וכוללת:
* **`ocsf.*`** — 3 מחלקות הליבה של OCSF (`AbstractServer`, `ConnectionToClient`, `AbstractClient`) מעודכנות ל-Java 25 (תמיכה במקביליות ו-`output.reset()` מסונכרן). **אין לערוך מחלקות אלו.**
* **`il.ac.braude.ocsfplus.protocol`** — `MessageEnvelope` (אכיפת `Serializable` בזמן קומפילציה, `correlationId`, `serializableList`) ו-`ResponseStatus`.
* **`il.ac.braude.ocsfplus.server`** — `EnhancedServer` (ניתוב `Command Dispatcher`, הגנת `try-catch`, Hooks לחיבור/ניתוק), `RequestHandler` ו-`ClientSessionManager` (Unicast, Group/Rooms, Broadcast וניקוי אוטומטי בניתוק).
* **`il.ac.braude.ocsfplus.client`** — `EnhancedClient` (תקשורת אסינכרונית מבוססת `CompletableFuture`, מאזיני `onPush` לעדכונים בזמן אמת, וסגירה נקייה `disconnect()`).

---

## איך מוסיפים את ה-Framework לפרויקטון שלכם (ל-Client ול-Server בנפרד)?

### אפשרות א' (מומלצת לפרויקטון): פרויקט Maven רב-מודולי (Multi-Module)
העתיקו את התיקייה `braude-ocsf-plus/` לתיקיית השורש של הפרויקטון שלכם והוסיפו אותה ל-`pom.xml` הראשי:
```xml
<modules>
    <module>braude-ocsf-plus</module>
    <module>my-project-common</module>
    <module>my-project-server</module>
    <module>my-project-client</module>
</modules>
```
ולאחר מכן הוסיפו את התלות הבאה ב-`pom.xml` של ה-**Server** ושל ה-**Client** (וגם ב-`common`):
```xml
<dependency>
    <groupId>il.ac.braude</groupId>
    <artifactId>braude-ocsf-plus</artifactId>
    <version>2.0.0</version>
</dependency>
```

### אפשרות ב': שני פרויקטים נפרדים לגמרי (Server בנפרד ו-Client בנפרד)
1. פתחו טרמינל בתוך תיקיית `braude-ocsf-plus` והריצו פעם אחת:
   ```bash
   mvn clean install
   ```
   פעולה זו מתקינה את `il.ac.braude:braude-ocsf-plus:2.0.0` במאגר ה-Maven המקומי (`~/.m2/repository`).
2. כעת הוסיפו את אותו בלוק `<dependency>` (ראו למעלה) לכל פרויקט Server ולכל פרויקט Client נפרד ולחצו **Reload Maven Project** ב-IntelliJ.
