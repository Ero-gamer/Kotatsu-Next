---
title: "Network & Cloudflare Bypass"
wiki_page_id: "page-network-cloudflare"
---

<details>
<summary>Relevant source files</summary>

The following files were used as context for generating this wiki page:

- [CHANGES.md](CHANGES.md)
- [README.md](README.md)
- [app/src/main/res/values/strings.xml](app/src/main/res/values/strings.xml)
- [app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt](app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt)
- [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt)
</details>

# Network & Cloudflare Bypass

The Network and Cloudflare Bypass system manages HTTP traffic, handles server-side protections, and implements sophisticated rate-limiting logic. It ensures uninterrupted access to manga sources by automatically navigating Cloudflare challenges and adapting request concurrency to prevent IP blocking.

Sources: [README.md:111-112](README.md#L111-L112), [CHANGES.md:154-170](CHANGES.md#L154-L170)

## Cloudflare Protection Management

Kotatsu Next monitors and interacts with Cloudflare protection states per manga source. The system tracks the `cfState` of each source, using `CloudFlareHelper` to identify if protection is detected.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt:233-241](app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt#L233-L241)

### Automatic CAPTCHA Solving
The application includes an automatic Cloudflare CAPTCHA solver that operates in the background. Users can manage this feature through a global setting to disable the auto-solver for all sources, which prevents background challenges from consuming resources or interrupting background tasks like update checks.

Sources: [README.md:111-112](README.md#L111-L112), [app/src/main/res/values/strings.xml:210-213](app/src/main/res/values/strings.xml#L210-L213)

```mermaid
flowchart TD
    Request[HTTP Request] --> Interceptor{CF Detected?}
    Interceptor -- Yes --> SolverEnabled{Solver Enabled?}
    Interceptor -- No --> Success[Proceed with Request]
    SolverEnabled -- Yes --> Solving[Background Solver Runs]
    SolverEnabled -- No --> Notification[Notify User: Solve Manual]
    Solving --> SolverSuccess{Success?}
    SolverSuccess -- Yes --> Success
    SolverSuccess -- No --> Error[Throw CaptchaRequiredException]
```

The diagram shows the logic flow when a Cloudflare challenge is encountered during a network request.
Sources: [app/src/main/res/values/strings.xml:210-213](app/src/main/res/values/strings.xml#L210-L213), [app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt:233-241](app/src/main/kotlin/org/koitharu/kotatsu/explore/data/MangaSourcesRepository.kt#L233-L241)

## Rate Limiting and Adaptive Concurrency

The network layer implements a process-wide concurrency limit and an adaptive gating mechanism to handle `429 Too Many Requests` responses effectively.

Sources: [CHANGES.md:154-170](CHANGES.md#L154-L170)

### Adaptive Gate Mechanism
The `AdaptiveGate` dynamically controls network concurrency for page downloads.
- **Initial State**: Concurrency starts at 4 requests.
- **Back-off**: Decreases concurrency by one for every `429` error (sampled once per 2 seconds).
- **Recovery**: Increases concurrency by one for every 20 successful requests.
- **Minimum**: Never drops below 1 concurrent request.

Sources: [CHANGES.md:162-166](CHANGES.md#L162-L166)

### Retry-After and Back-off Logic
`RateLimitInterceptor` handles server-side delay instructions. If a server provides a `Retry-After` header, the system parses HTTP-date values or delay seconds to calculate the required wait time from the current moment. Without a header, the system uses an exponential backoff strategy (2s, 4s, 8s, up to 16s) with added jitter.

Sources: [CHANGES.md:144-150](CHANGES.md#L144-L150), [CHANGES.md:157-160](CHANGES.md#L157-L160)

| Feature | Behavior |
| :--- | :--- |
| **Max Concurrent Downloads** | Limited to 2 process-wide permits to avoid overwhelming servers. |
| **Exponential Backoff** | 2s -> 4s -> 8s -> 16s (Cap) + Jitter. |
| **Retry-After Parsing** | Supports HTTP-date and integer seconds; converts to relative milliseconds. |
| **Adaptive Gate** | Starts at 4 threads; scales based on success/failure ratio. |

Sources: [CHANGES.md:154-166](CHANGES.md#L154-L166)

## Advanced Network Configuration

The application provides several low-level network configurations to bypass regional or ISP-level restrictions.

### DNS and Proxy Support
- **DNS over HTTPS (DoH)**: Allows the app to bypass DNS-based blocking by using encrypted DNS queries.
- **Proxy Support**: Supports user-defined proxy addresses, ports, and optional authentication (username/password).
- **Image Optimization Proxy**: Optionally uses the `wsrv.nl` service to reduce traffic and potentially speed up image loading.

Sources: [app/src/main/res/values/strings.xml:350-355](app/src/main/res/values/strings.xml#L350-L355), [app/src/main/res/values/strings.xml:433-437](app/src/main/res/values/strings.xml#L433-L437), [app/src/main/res/values/strings.xml:445-449](app/src/main/res/values/strings.xml#L445-L449)

### Mirror and Domain Switching
The app can automatically switch between available mirrors for a manga source if errors are encountered on the primary domain. This is managed by the `mirror_switching` setting.

Sources: [app/src/main/res/values/strings.xml:412-414](app/src/main/res/values/strings.xml#L412-L414)

```mermaid
sequenceDiagram
    participant App as App Core
    participant Interceptor as RateLimitInterceptor
    participant Server as Source Server
    App->>Interceptor: Execute Request
    Interceptor->>Server: GET /manga/page/1
    Server-->>Interceptor: 429 Too Many Requests (Retry-After: 5s)
    Note right of Interceptor: Parse Retry-After
    Interceptor->>Interceptor: Wait 5000ms
    Interceptor->>Server: GET /manga/page/1 (Retry)
    Server-->>Interceptor: 200 OK
    Interceptor-->>App: Return Response
```

The sequence diagram illustrates how the `RateLimitInterceptor` pauses and retries requests based on server instructions.
Sources: [CHANGES.md:144-150](CHANGES.md#L144-L150), [CHANGES.md:157-160](CHANGES.md#L157-L160)

## External Link Resolution

`MangaLinkResolver` handles the redirection of external URLs and internal `kotatsu://` schemes. It attempts to resolve public URLs by checking the local data repository first, then falling back to the `MangaLoaderContext` for remote resolution.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt:25-45](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt#L25-L45)

### URI Scheme Support
- **Internal**: `kotatsu://manga?source=...&url=...` or `kotatsu://manga?id=...`
- **External**: Standard HTTP/HTTPS URLs which are matched against known source domains using Levenshtein distance for title matching if exact URLs are not found.

Sources: [app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt:53-70](app/src/main/kotlin/org/koitharu/kotatsu/core/parser/MangaLinkResolver.kt#L53-L70)

The Network & Cloudflare Bypass system is critical for maintaining the high availability of manga content in Kotatsu Next. By combining adaptive rate limiting, automatic protection bypass, and flexible DNS/Proxy options, the application maintains connectivity even against aggressive anti-bot measures.
