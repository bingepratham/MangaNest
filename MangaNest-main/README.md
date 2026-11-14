# 📚 MangaNest

> **A native Android manga & manhwa reading application built with Java.**

MangaNest is an Android application designed to provide a simple and focused experience for **discovering manga, exploring titles, tracking reading progress, and reading chapters** in a dedicated reader.

The project combines the **AniList GraphQL API** for manga metadata and user-related functionality with web-based manga sources for chapter and page content.

---

## ✨ Features

* 🔎 **Manga & Manhwa Search**
* 📚 **Manga Details & Metadata**
* 📖 **Dedicated Chapter Reader**
* 📱 **Vertical Reading Experience**
* 🔍 **Page Zoom Support**
* ⚡ **Image Loading & Caching**
* 📌 **Reading Progress Tracking**
* 🔄 **AniList Integration**
* 🔐 **AniList Authentication**
* 🌐 **Multiple Manga Sources**
* 💾 **Local Data Persistence**

---

## 🛠️ Tech Stack

### Android

* **Java**
* **Android SDK**
* **Gradle**
* **RecyclerView**

### APIs & Data

* **AniList GraphQL API**
* **Jsoup** — HTML parsing and web scraping

### Libraries

* **Glide** — image loading and caching
* **PhotoView** — image zooming
* **Room** — local persistence

---

## 🏗️ How MangaNest Works

MangaNest separates manga metadata from chapter content.

```text
                    ┌─────────────────┐
                    │    MangaNest    │
                    │   Android App   │
                    └────────┬────────┘
                             │
              ┌──────────────┴──────────────┐
              │                             │
              ▼                             ▼
      ┌───────────────┐             ┌────────────────┐
      │    AniList    │             │ Manga Sources  │
      │  GraphQL API  │             │                │
      └───────┬───────┘             └───────┬────────┘
              │                             │
              ▼                             ▼
       Manga Metadata              Chapters & Pages
              │                             │
              └──────────────┬──────────────┘
                             ▼
                    ┌─────────────────┐
                    │ MangaNest      │
                    │ Reader         │
                    └─────────────────┘
```

### AniList

AniList is used for manga-related metadata and user functionality, including:

* Manga titles
* Cover artwork
* Descriptions
* Genres
* Chapter information
* Manga status
* User lists
* Reading progress
* User authentication

### Manga Sources

Chapter and page content is retrieved through supported third-party manga sources.

MangaNest uses a source-based approach so that individual sources can be implemented independently.

This makes it possible to add additional sources without rebuilding the entire application around a single website.

---

## 📖 Reader

The MangaNest reader is designed around a **vertical scrolling experience**, making it suitable for the way manga and manhwa are commonly read on mobile devices.

The reader includes:

* Fullscreen reading
* Vertical page scrolling
* Image caching
* Image preloading
* Page zooming
* Chapter navigation
* Reading-position persistence

---

## 🔐 AniList Integration

MangaNest integrates with the **AniList GraphQL API** to connect the application with AniList's manga ecosystem.

This allows the application to work with user-specific information such as manga lists and reading progress.

Authentication is handled through **AniList OAuth**.

> API credentials and other sensitive configuration values should never be committed to the repository.

---

## 🌐 Manga Source Architecture

One of the goals of MangaNest is to avoid tightly coupling the application to a single manga website.

The source layer follows a common interface-based approach:

```text
                 Manga Source
                      │
          ┌───────────┴───────────┐
          │                       │
          ▼                       ▼
     MangaPill                MangaKatana
          │                       │
          └───────────┬───────────┘
                      ▼
               Common Interface
                      │
                      ▼
                MangaNest
```

Each source is responsible for obtaining its own manga, chapter, and page information.

This makes the system easier to extend and maintain.

---

## 💾 Local Persistence

MangaNest maintains local reading-related data so users can continue their reading experience without losing their previous position.

Local persistence is also used to reduce unnecessary repeated operations and improve the overall user experience.

---

## 📂 Project Structure

The repository follows a standard Android Gradle project structure:

```text
MangaNest/
│
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── java/
│   │       └── res/
│   │
│   ├── build.gradle.kts
│   └── proguard-rules.pro
│
├── gradle/
│
├── .gitignore
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
└── settings.gradle.kts
```

---

## 🚀 Getting Started

### Prerequisites

* Android Studio
* Android SDK
* JDK compatible with the project's Gradle configuration
* Android device or emulator
* AniList account for AniList-dependent functionality

### Clone the repository

```bash
git clone https://github.com/a1pratham/MangaNest.git
```

### Open the project

Open the cloned repository in **Android Studio** and allow Gradle to sync the project.

### Configure AniList

If OAuth credentials are required by the current configuration, add them according to the project's setup.

**Do not commit private credentials to GitHub.**

### Run

Select an Android emulator or connected device and run the `app` configuration.

---

## 🖼️ Screenshots

Screenshots will be added soon.

| Home        | Manga Details |
| ----------- | ------------- |
| Coming soon | Coming soon   |

| Reader      | Search      |
| ----------- | ----------- |
| Coming soon | Coming soon |

---

## 🗺️ Roadmap

MangaNest is an evolving project.

### Planned improvements

* [ ] Improve MVVM implementation
* [ ] Further separate UI and data layers
* [ ] Improve source management
* [ ] Add more manga sources
* [ ] Reading history
* [ ] Bookmarks / favorites
* [ ] Offline chapter downloads
* [ ] Improved offline reading
* [ ] Better error handling
* [ ] Improved loading states
* [ ] UI/UX improvements
* [ ] Performance optimizations

---

## 🎯 Why I Built MangaNest

MangaNest was built as a practical Android development project to explore how a real-world content-driven mobile application can be designed and implemented.

Through the project, I worked with:

* Native Android development
* Java
* GraphQL APIs
* OAuth authentication
* Web scraping
* HTML parsing
* Image-heavy applications
* Image caching and preloading
* Local data persistence
* Multiple data sources
* Mobile reading interfaces

The project is also an ongoing opportunity to improve my understanding of Android architecture, application performance, and software design.

---

## ⚠️ Disclaimer

MangaNest does **not host or own manga or manhwa content**.

The application uses third-party APIs and web sources to retrieve metadata and/or content. MangaNest does not claim ownership of any manga, manhwa, artwork, images, or other copyrighted material accessed through those sources.

All respective content belongs to its original creators, publishers, and copyright holders.

MangaNest is intended primarily as a **personal learning and development project**.

---

## 👨‍💻 Author

### Pratham Ukey

MangaNest is designed and developed by **Pratham Ukey** as a personal Android development project.

If you find the project interesting, feel free to explore the code, open an issue, or contribute improvements.

---

## ⭐ Support

If you like the project, consider giving the repository a ⭐ on GitHub.

It helps the project get noticed and motivates further development.

---

**MangaNest — Discover. Read. Keep Going.**
