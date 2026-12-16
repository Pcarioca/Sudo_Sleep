# Sudo Sleep API v1 — referință pentru toate cele 49 de endpoint-uri

Am inventariat toate cele **49 de operații HTTP** din PDF-ul Swagger și am verificat în codul branch-ului `sudo-sleep-backend` validările și regulile care nu apar în exemplele Swagger. URL-ul public de mai jos este cel confirmat după corecția HTTPS. Am folosit PDF-ul pentru inventarul complet, deoarece nu am putut prelua direct specificația live din această sesiune. [Swagger UI](https://oem-yoga-slim-6-14apu8.tail534c9f.ts.net:8443/swagger-ui/index.html) · [Swagger UI.pdf](https://chatgpt.com/library?file_id=libfile_131708e7b510819186a314c1bf905562&account_id=personal) · [Codul backendului](https://github.com/Pcarioca/Sudo_Sleep/tree/sudo-sleep-backend/backend)

**Base URL:** `https://oem-yoga-slim-6-14apu8.tail534c9f.ts.net:8443/`

| Grup | Operații |
|---|---:|
| Autentificare | 7 |
| Utilizatori | 6 |
| Semestre | 8 |
| Materii | 5 |
| Activități obligatorii | 5 |
| Orar | 8 |
| Note | 5 |
| Evenimente academice | 5 |
| **Total** | **49** |

## Convenții comune

- Cele șapte rute `/api/auth/**` sunt publice. Celelalte rute `/api/**` cer `Authorization: Bearer <accessToken>`. În Swagger, folosești butonul **Authorize** cu tokenul de acces primit de la autentificare.
- Resursele academice sunt legate de contul autentificat. Pentru rutele cu `userId`, acesta trebuie să fie ID-ul utilizatorului curent. Pentru o materie, notă sau intrare în orar, accesul se verifică prin resursa căreia îi aparține.
- Parametrii din `{acolade}` sunt obligatorii și fac parte din cale. ID-urile sunt întregi pe 64 de biți. Săptămânile și zilele numerice sunt întregi. Datele calendaristice se trimit ca `YYYY-MM-DD`, iar orele ca `HH:mm`, de exemplu `08:00`.
- Când indic un body, cererea folosește `Content-Type: application/json`. Proprietățile listate în modelele de răspuns descriu câmpurile returnate. Valorile demonstrative din Swagger, precum `id: 0`, nu sunt ID-uri pe care să le reutilizezi.
- `200 OK` poate returna un obiect sau o listă. `201 Created` returnează resursa creată ori, la înregistrare, sesiunea autentificată. `204 No Content` înseamnă succes cu răspuns gol.
- Erorile aplicației pot veni ca `application/problem+json`. În răspunsul de login pe care l-ai testat apar `title`, `status`, `detail` și `instance`. În general, `400` indică date invalide, `401` autentificare absentă sau invalidă, `403` acces interzis, `404` resursă inexistentă și `409` un conflict, precum un duplicat sau o suprapunere în orar. Disponibilitatea fiecărui cod depinde de operație. [README backend](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/README.md)

## 1. Autentificare — 7 endpoint-uri

Răspunsul comun **`AuthResponse`** conține `accessToken`, `refreshToken`, `tokenType`, `expiresInSeconds`, `user` și `activeSemesterId`. `accessToken` autorizează cererile API, iar `refreshToken` se trimite la ruta de reîmprospătare. `expiresInSeconds` este durata de valabilitate a tokenului de acces, în secunde. `user` are structura de profil descrisă mai jos. `activeSemesterId` indică semestrul pe care clientul îl poate deschide după autentificare. Backendul alege semestrul cel mai recent după data de început sau creează unul implicit, cu 14 săptămâni, dacă utilizatorul nu are încă semestre.

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 1 | `POST /api/auth/register` | Body cu `displayName`, `email`, `password`. Numele este obligatoriu și are maximum 100 de caractere. E-mailul trebuie să fie valid și are maximum 255 de caractere. Parola are 8–128 de caractere. Serverul normalizează adresa de e-mail și creează contul local, semestrul inițial și sesiunea. Returnează **201** cu `AuthResponse`. Un e-mail deja înregistrat produce **409**. |
| 2 | `POST /api/auth/login` | Body cu `email` și `password`, ambele obligatorii. E-mailul are format valid și maximum 255 de caractere, iar parola are maximum 128. Returnează **200** cu `AuthResponse`. Dacă datele sunt greșite, returnează **401** cu mesajul `Invalid email or password`, exact cum ai văzut la testul prin `curl`. |
| 3 | `POST /api/auth/refresh` | Body cu `refreshToken`. Verifică tokenul de reîmprospătare și emite o nouă pereche de tokenuri. Returnează **200** cu `AuthResponse`. Clientul trebuie să folosească perechea din noul răspuns. Dacă tokenul este invalid ori contul a dispărut, sesiunea trebuie refăcută prin autentificare. |
| 4 | `POST /api/auth/oauth/google` | Body cu `idToken`, tokenul de identitate primit de client de la Google. Backendul îl verifică și autentifică, creează sau asociază contul conform regulilor de identitate ale aplicației. Returnează **200** cu `AuthResponse`. Verificarea depinde de configurarea `GOOGLE_WEB_CLIENT_ID`. |
| 5 | `POST /api/auth/oauth/facebook` | Body cu `accessToken`, aici fiind tokenul Facebook, distinct de tokenul de acces Sudo Sleep. Backendul verifică identitatea și autentifică, creează sau asociază contul, după caz. Returnează **200** cu `AuthResponse`. Integrarea folosește `FACEBOOK_APP_ID` și `FACEBOOK_APP_SECRET` din configurația backendului. |
| 6 | `POST /api/auth/forgot-password` | Body cu `email`. Inițiază trimiterea unui cod de resetare de **6 cifre**, valabil **15 minute**. Returnează **200** cu `{ "message": "..." }`. Mesajul de succes este generic, astfel încât răspunsul să nu dezvăluie dacă adresa are cont. Codul este livrat separat, prin fluxul de e-mail. |
| 7 | `POST /api/auth/reset-password` | Body cu `email`, `code` și `newPassword`. Trimite codul ca șir, pentru a păstra eventualele zerouri inițiale. Codul emis are șase cifre, deși validarea de lungime a DTO-ului acceptă 6–64 de caractere. Parola nouă are 8–128 de caractere. Un cod valid și neutilizat schimbă parola. Returnează **200** cu `{ "message": "..." }`. Un cod invalid, expirat sau deja utilizat produce **400**. Apoi clientul poate face login cu noua parolă. |

[Implementarea autentificării](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/AuthService.java)

## 2. Utilizatori — 6 endpoint-uri

**Profilul returnat** conține `id`, `email`, `displayName`, `authProvider`, `hasCompletedOnboarding`, `defaultReminderOffsetsCsv`, `createdAt`. `authProvider` identifică tipul de autentificare, de exemplu `LOCAL`, `GOOGLE` sau `FACEBOOK`. `createdAt` este momentul creării contului. Preferințele pentru remindere sunt reprezentate printr-un șir CSV.

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 8 | `GET /api/users/me` | Fără parametri și fără body. Identifică utilizatorul din token și returnează profilul propriu cu **200**. Îl poți folosi la restaurarea sesiunii pentru a afla starea de onboarding și preferințele contului. |
| 9 | `PUT /api/users/me` | Body cu `displayName` obligatoriu, maximum 100 de caractere. Poate include `email` valid, maximum 255, `hasCompletedOnboarding` boolean și `defaultReminderOffsetsCsv`, maximum 64 de caractere. Actualizează profilul propriu și returnează profilul rezultat cu **200**. Un e-mail preluat de alt cont produce **409**. |
| 10 | `DELETE /api/users/me` | Fără body. Șterge contul autentificat și datele care îi aparțin. Returnează **204**. E o ștergere de cont, cu efect asupra datelor academice dependente. |
| 11 | `GET /api/users/{id}` | `id` trebuie să fie ID-ul utilizatorului autentificat. Returnează același model de profil cu **200**. |
| 12 | `PUT /api/users/{id}` | `id` trebuie să coincidă cu utilizatorul autentificat. Body cu `email` și `displayName`, ambele obligatorii, cu aceleași limite de 255 și 100. Actualizează aceste două câmpuri și returnează profilul cu **200**. Operația pe `/me` este cea care expune și câmpurile de onboarding și remindere în body. |
| 13 | `DELETE /api/users/{id}` | `id` trebuie să fie al contului curent. Șterge utilizatorul și datele lui dependente. Returnează **204**. |

[Controllerul de utilizatori](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/controller/UserController.java)

## 3. Semestre — 8 endpoint-uri

**Body-ul de creare și actualizare** conține `name`, `startDate` și `weeksCount`. Numele este obligatoriu și are maximum 100 de caractere. `startDate` este obligatorie și trebuie să cadă într-o **zi de luni**, care reprezintă începutul săptămânii 1. `weeksCount`, dacă este trimis, este între **1 și 52**. Valoarea implicită la creare este **14**.

**Semestrul returnat** conține `id`, `userId`, `name`, `startDate`, `weeksCount` și `currentWeek`. `currentWeek` este calculat în raport cu data de început a semestrului. Orarul folosește această numerotare relativă, iar anul și săptămâna ISO se folosesc pentru anularea unei apariții concrete.

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 14 | `GET /api/semesters` | Listează semestrele contului autentificat cu **200**, în ordine descrescătoare după `startDate`. |
| 15 | `POST /api/semesters` | Creează un semestru pentru utilizatorul autentificat, folosind body-ul de mai sus. Returnează **201** cu noul semestru. |
| 16 | `GET /api/users/{userId}/semesters` | Listează semestrele utilizatorului indicat, de la data de început cea mai recentă. `userId` trebuie să fie al contului autentificat. Returnează **200** cu o listă de semestre. |
| 17 | `POST /api/users/{userId}/semesters` | Creează un semestru pentru `userId`, care trebuie să fie al contului curent. Aceleași câmpuri și validări ca la crearea pe `/api/semesters`. Returnează **201**. |
| 18 | `GET /api/semesters/{id}` | `id` este ID-ul semestrului. Returnează **200** cu detaliile, inclusiv `currentWeek`. |
| 19 | `PUT /api/semesters/{id}` | Actualizează semestrul cu body-ul descris mai sus și returnează **200**. Serverul respinge cu **400** reducerea duratei dacă există intrări în orar care se întind după noua ultimă săptămână. |
| 20 | `DELETE /api/semesters/{id}` | Șterge semestrul și datele academice dependente, inclusiv materiile, notele, evenimentele și orarul. Returnează **204**. |
| 21 | `GET /api/semesters/{id}/gpa` | Returnează **200** cu `semesterId`, `subjectsWithGrades` și `gpa`. Calculează întâi media ponderată în cadrul fiecărei materii, apoi face media acelor rezultate, acordând aceeași contribuție fiecărei materii cu note. Dacă nu există materii cu note, `gpa` este `null`. |

De exemplu, dacă o materie are media ponderată `9`, iar alta `7`, `gpa` este `8`, indiferent câte note a avut fiecare materie. [Logica semestrelor](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/SemesterService.java) · [Calculul mediilor](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/GradeMath.java)

## 4. Materii — 5 endpoint-uri

**Materia returnată** conține `id`, `semesterId`, `name`, `colorHex`, `requirements`, `gradeCount`, `arithmeticAverage`, `weightedAverage`. `requirements` reprezintă activitățile obligatorii, fiecare cu `id`, `subjectId`, `activityType`, `customTypeName` și `scheduled`. Mediile sunt `null` în lipsa notelor.

La creare și actualizare, `name` este obligatoriu și are maximum 150 de caractere, iar `colorHex` este obligatoriu în format `#RRGGBB`, de exemplu `#0288D1`. Numele duplicat în același semestru poate produce **409**.

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 22 | `GET /api/semesters/{semesterId}/subjects` | Returnează **200** cu materiile semestrului, ordonate după nume. Fiecare include activitățile și sumarul notelor, astfel încât ecranul de materii să poată afișa ambele dintr-o singură cerere. |
| 23 | `POST /api/semesters/{semesterId}/subjects` | Body cu `name`, `colorHex` și, opțional, lista `requirements`. Fiecare element din listă descrie `activityType` și, după caz, `customTypeName`. Creează materia și activitățile furnizate și returnează **201** cu materia completă. Activitățile create se plasează în orar printr-o operație separată. |
| 24 | `GET /api/subjects/{id}` | Returnează **200** cu materia identificată prin `id`, activitățile sale și sumarul mediilor. |
| 25 | `PUT /api/subjects/{id}` | Trimite `name` și `colorHex`. Actualizează numele și culoarea și returnează **200** cu materia actualizată. Pentru schimbarea tipului unei activități folosești ruta dedicată activității. |
| 26 | `DELETE /api/subjects/{id}` | Șterge materia, activitățile ei, notele și intrările în orar care depind de acele activități. Returnează **204**. |

[Logica materiilor](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/SubjectService.java)

## 5. Activități obligatorii — 5 endpoint-uri

O activitate obligatorie spune **ce trebuie pus în orar** pentru o materie. De exemplu, „laborator la Mobile Systems” este activitatea, iar „marți 20:00–22:00, săptămânile 1–14” este intrarea ei în orar.

**Body-ul** conține `activityType`, obligatoriu, și `customTypeName`, maximum 100 de caractere. Tipurile sunt `LECTURE`, `LABORATORY`, `SEMINAR`, `PRACTICAL_WORK` și `CUSTOM`. Pentru `CUSTOM` se folosește un nume personalizat.

**Activitatea returnată** conține `id`, `subjectId`, `activityType`, `customTypeName`, `scheduled`. `scheduled` indică dacă activitatea are o intrare în orar.

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 27 | `GET /api/subjects/{subjectId}/requirements` | Returnează **200** cu lista activităților materiei, în ordinea crescătoare a ID-urilor. Include atât activitățile programate, cât și pe cele neprogramate. |
| 28 | `POST /api/subjects/{subjectId}/requirements` | Adaugă o activitate la materia indicată, folosind body-ul descris mai sus. Returnează **201** cu activitatea și ID-ul necesar pentru a o pune în orar. |
| 29 | `PUT /api/requirements/{id}` | Actualizează tipul activității și, după caz, numele personalizat. `id` este ID-ul activității, nu al materiei. Returnează **200** cu activitatea actualizată. |
| 30 | `DELETE /api/requirements/{id}` | Șterge activitatea și intrările ei în orar. Returnează **204**. |
| 31 | `GET /api/semesters/{semesterId}/requirements/unscheduled` | Returnează **200** cu activitățile semestrului care încă nu au o intrare în orar. Fiecare rezultat conține `requirementId`, `subjectId`, `subjectName`, `colorHex`, `activityType`, `customTypeName`. Acesta este setul de date pentru bannerul sau lista activităților neprogramate. |

[Logica activităților obligatorii](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/ActivityRequirementService.java)

## 6. Orar — 8 endpoint-uri

### Body-ul unui interval

| Câmp | Semnificație și validare |
|---|---|
| `dayOfWeek` | Obligatoriu. `1` înseamnă luni, `7` duminică. |
| `startTime`, `endTime` | Obligatorii, ca `08:00` și `10:00`. Sfârșitul trebuie să fie după început. Grila permite intervale între **08:00 și 22:00**, cu o durată maximă de **4 ore**. |
| `weekFrom`, `weekTo` | Prima și ultima săptămână de semestru, inclusiv. Implicit, de la `1` până la ultima săptămână a semestrului. Intervalul trebuie să fie în interiorul semestrului. |
| `weekParity` | `ALL`, `ODD` sau `EVEN`. Implicit `ALL`. Dacă alegi paritate, intervalul trebuie să conțină cel puțin o săptămână care o respectă. |
| `room` | Sală, maximum 100 de caractere. |
| `teacher` | Profesor, maximum 150 de caractere. |
| `notes` | Observații, maximum 500 de caractere. |
| `notificationsEnabled` | Boolean pentru remindere. Implicit `true` pentru o intrare nouă. |
| `reminderOffsetsCsv` | Șir opțional, maximum 64 de caractere, cu minutele înainte de început, de exemplu `15,60`. |

**Intrarea returnată** conține `id`, `requirementId`, `subjectId`, `subjectName`, `colorHex`, `activityType`, `customTypeName`, toate câmpurile intervalului de mai sus și `canceledIsoWeeks`. `canceledIsoWeeks` conține anulările punctuale, ca `202648` pentru săptămâna ISO 48 din 2026.

**Regula conflictului:** două intrări trebuie să cadă în aceeași zi, să se suprapună în timp și să aibă cel puțin o săptămână comună după aplicarea parității. `08:00–10:00` și `10:00–12:00` sunt adiacente și nu se suprapun. Două laboratoare la aceeași oră pot coexista dacă unul apare numai în săptămânile pare, iar celălalt numai în cele impare. [Regulile orarului](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/TimetableService.java)

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 32 | `GET /api/semesters/{semesterId}/timetable` | Returnează **200** cu intrările semestrului. Query opțional `week`, de exemplu `?week=6`, pentru aparițiile din săptămâna 6 de semestru. Filtrul ține cont de interval, paritate și anulările pentru săptămâna respectivă. O săptămână în afara semestrului produce **400**. Fără query, primești orarul semestrului cu recurențele și anulările lor. |
| 33 | `POST /api/semesters/{semesterId}/timetable/conflicts` | Primește body-ul intervalului propus. Query opțional `excludeEntryId` exclude intrarea pe care o muți din comparație. Query opțional `isoYearWeek` permite ignorarea intrărilor anulate în acea săptămână ISO. Returnează **200** cu lista intrărilor care se suprapun, sau `[]` dacă nu există coliziuni. Operația este o previzualizare și nu salvează intervalul. |
| 34 | `POST /api/requirements/{requirementId}/timetable-entries` | Programează activitatea indicată de `requirementId`. Primește body-ul intervalului. `force` este un query boolean cu implicit `false`. Dacă există coliziuni, răspunsul este **409** cu intrările care se suprapun în `conflicts`. Cu `?force=true` poți salva în ciuda coliziunii, iar validările intervalului rămân aplicabile. Succesul este **201** cu intrarea nouă. |
| 35 | `GET /api/timetable-entries/{id}` | Returnează **200** cu o intrare existentă, inclusiv asocierea la materie și activitate, recurența, reminderele și săptămânile ISO anulate. |
| 36 | `PUT /api/timetable-entries/{id}` | Mută sau editează intrarea folosind același body. Intrarea curentă este exclusă din verificarea coliziunilor. `force` are implicit `false`. Returnează **200** cu intrarea actualizată sau **409** cu `conflicts`. Dacă utilizatorul acceptă suprapunerea, clientul poate retrimite cu `?force=true`. |
| 37 | `DELETE /api/timetable-entries/{id}` | Elimină intrarea recurentă din orar și returnează **204**. Activitatea rămâne definită pe materie și poate apărea din nou la neprogramate dacă nu mai are intrări în orar. |
| 38 | `PUT /api/timetable-entries/{id}/cancellations/{isoYearWeek}` | Fără body. Marchează anularea unei singure apariții, identificată prin `YYYYWW`, de exemplu `202648`. Păstrează regula recurentă pentru celelalte săptămâni. Returnează **200** cu intrarea actualizată și `canceledIsoWeeks`. |
| 39 | `DELETE /api/timetable-entries/{id}/cancellations/{isoYearWeek}` | Fără body. Elimină anularea punctuală, astfel încât apariția să reintre în orarul acelei săptămâni dacă regula recurentă o include. Returnează **200** cu intrarea actualizată. |

Pentru un ecran de editare, fluxul este `GET` pentru a încărca intrarea, `POST .../timetable/conflicts?excludeEntryId=...` pentru previzualizare și `PUT` pentru salvare. Clientul trebuie să poată trata `409` și la salvare, deoarece orarul se poate schimba după previzualizare. [Controllerul de orar](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/controller/TimetableController.java)

## 7. Note — 5 endpoint-uri

**Body-ul** conține `score` și `weight`. `score` este obligatoriu, în intervalul **1.00–10.00**, cu maximum două zecimale. `weight` este opțional și trebuie să fie strict pozitiv dacă este furnizat, cu maximum trei cifre înainte de separatorul zecimal și două după. Valoarea implicită este `1.00`.

**Nota returnată** conține `id`, `subjectId`, `score` și `weight`. Media aritmetică este `sum(score) / număr note`. Media ponderată este `sum(score × weight) / sum(weight)`. De exemplu, pentru `10` cu pondere `3` și `6` cu pondere `1`, media aritmetică este `8`, iar cea ponderată este `9`. Rezultatele sunt rotunjite la două zecimale.

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 40 | `GET /api/subjects/{subjectId}/grades` | Returnează **200** cu notele materiei, în ordine crescătoare după ID. |
| 41 | `POST /api/subjects/{subjectId}/grades` | Adaugă o notă cu `score` și, opțional, `weight`. Returnează **201** cu nota salvată. |
| 42 | `PUT /api/grades/{id}` | Actualizează nota identificată de `id`. Trimite `score` și, dacă dorești altă pondere decât valoarea implicită, `weight`. În implementare, omiterea ponderii la acest `PUT` aplică `1.00`, inclusiv dacă nota avea anterior altă pondere. Returnează **200** cu nota actualizată. |
| 43 | `DELETE /api/grades/{id}` | Șterge nota și returnează **204**. Calculele ulterioare ale mediilor folosesc notele rămase. |
| 44 | `GET /api/subjects/{subjectId}/grades/summary` | Returnează **200** cu `subjectId`, `gradeCount`, `arithmeticAverage` și `weightedAverage`. Fără note, `gradeCount` este `0`, iar ambele medii sunt `null`. |

[Logica notelor](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/GradeService.java) · [Calculul mediilor](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/GradeMath.java)

## 8. Evenimente academice — 5 endpoint-uri

Un eveniment este o apariție la o **dată concretă**, de exemplu un examen sau un termen de predare. Poate aparține unei materii sau poate fi un eveniment general al semestrului.

| Câmp din body | Semnificație și validare |
|---|---|
| `subjectId` | Opțional. Dacă este trimis, materia trebuie să aparțină aceluiași semestru. `null` permite un eveniment general. |
| `title` | Obligatoriu, maximum 150 de caractere. |
| `eventType` | Obligatoriu. Valorile sunt `EXAM`, `MIDTERM`, `PROJECT_DEADLINE`, `QUIZ`, `CUSTOM_EVENT`. |
| `eventDate` | Obligatoriu, de forma `YYYY-MM-DD`. |
| `startTime`, `endTime` | Obligatorii. `endTime` trebuie să fie după `startTime`. |
| `room`, `notes` | Opționale. Maximum 100 de caractere pentru sală și 500 pentru observații. |
| `colorHex` | Opțional, în format `#RRGGBB`. Dacă lipsește, backendul folosește culoarea materiei asociate, când există, sau culoarea implicită a evenimentului. |
| `notificationsEnabled` | Opțional, implicit `true`. |
| `reminderOffsetsCsv` | Opțional, maximum 64 de caractere. Exemplul Swagger `15,60,1440` reprezintă 15 minute, o oră și o zi înainte. |

**Evenimentul returnat** include `id`, `semesterId`, `subjectId`, `subjectName`, `title`, `eventType`, `eventDate`, `startTime`, `endTime`, `room`, `notes`, `colorHex`, `notificationsEnabled`, `reminderOffsetsCsv`.

| # | Endpoint | Intrare, comportament și răspuns |
|---|---|---|
| 45 | `GET /api/semesters/{semesterId}/events` | Returnează **200** cu evenimentele semestrului. Query opționale `from` și `to`, ca date ISO. De exemplu, `?from=2026-11-01&to=2026-11-30` încarcă evenimentele din noiembrie. Dacă ambele sunt furnizate, `to` trebuie să fie cel puțin egal cu `from`; un interval inversat produce **400**. |
| 46 | `POST /api/semesters/{semesterId}/events` | Creează un eveniment în semestrul indicat folosind body-ul de mai sus. Returnează **201** cu evenimentul. O materie existentă din alt semestru sau un interval orar invalid produce **400**. |
| 47 | `GET /api/events/{id}` | Returnează **200** cu detaliile unui singur eveniment, inclusiv materia asociată și setările reminderului. |
| 48 | `PUT /api/events/{id}` | Actualizează evenimentul cu același model de body folosit la creare. Poți schimba tipul, data, orele, locul, materia asociată și reminderele. `subjectId: null` îl face eveniment general în semestrul său. Returnează **200** cu evenimentul actualizat. |
| 49 | `DELETE /api/events/{id}` | Șterge evenimentul indicat și returnează **204**. |

[Controllerul de evenimente](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/controller/AcademicEventController.java) · [Logica evenimentelor](https://github.com/Pcarioca/Sudo_Sleep/blob/sudo-sleep-backend/backend/src/main/java/com/sudosleep/backend/service/AcademicEventService.java)

### Cum se leagă endpoint-urile în aplicația Android

1. **Sesiunea** începe cu `register`, `login` sau OAuth. Răspunsul dă tokenurile, profilul și `activeSemesterId`. Pe baza profilului, aplicația poate decide dacă deschide onboardingul.
2. **Dashboardul** poate porni de la `activeSemesterId` și încărca detaliile semestrului, materiile, media, orarul săptămânii, evenimentele și activitățile neprogramate.
3. **Crearea orarului** pornește de la o materie cu activități obligatorii. Alegi activitatea, previzualizezi coliziunile, apoi creezi intrarea folosind `requirementId`. Pentru editări folosești `id` al intrării.
4. **Catalogul** pornește de la `subjectId`. Poți încărca notele individuale sau numai sumarul. După o modificare, sumarul materiei și GPA-ul semestrului reflectă noile note la următoarea cerere.
5. **Agenda** folosește evenimentele datate, cu `from` și `to` pentru intervalul afișat. Pentru o singură apariție anulată din orarul recurent se folosește ruta `cancellations`, cu săptămâna ISO, nu ruta de evenimente.