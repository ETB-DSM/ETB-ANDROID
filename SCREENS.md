# SCREENS.md

This document describes every screen in the AI-Cane Android app for a design agent.
Apply the design system defined in `DESIGN.md` to all screens.

---

## Service Context

AI-Cane is a smart cane companion app for visually impaired users.
The app is operated primarily by the user (visually impaired) or their guardian to:
- Register an account and connect the smart cane over BLE (no server device registration)
- Register destinations with OCR target text for the cane to identify
- Start walking navigation — the app calculates direction actions and sends them to the cane, which gives vibration feedback

**Design priority**: High contrast, large touch targets, minimal clutter.
The app is used while walking outdoors.

---

## Screen List

### 1. Splash / Onboarding Entry

**Purpose**: App entry point. Route to Login if token exists, else to Signup.

**Layout**:
- Full-screen black band (`hero-band-dark`)
- Center: App name "AI-Cane" in `display-xl` white
- Below: Tagline in `body-lg` white, muted

**No interactive elements.** Auto-navigates after 1.5s.

---

### 2. Signup Screen

**Purpose**: Create a new account with email and password.

**Layout**: a 3-step wizard (`StepIndicator`, "N/3 단계"), not a single form — each
step transitions with a fade + slide, back arrow steps back within the wizard
before popping the screen.
- Top: Back arrow icon + step indicator ("N/3 단계")
- **Step 1 — Email**: Headline "회원가입" (`display-md`), email input (`text-input`,
  label "이메일"), divider "또는", Google 가입 button (`button-secondary`, full-width
  pill), primary CTA "다음"
- **Step 2 — Name**: Headline "이름", name input (label "이름", caption: 보호자에게
  표시된다는 안내), primary CTA "다음"
- **Step 3 — Password**: Headline "비밀번호", password input + password confirm
  input (inline mismatch error), primary CTA "회원가입"
- Bottom link (step 1 only): "이미 계정이 있으신가요? 로그인" (`link-blue`)

**States**:
- Input error: red border + `caption` error message below field
- Loading: CTA button disabled, spinner inside pill

---

### 3. Email Verification Screen

**Purpose**: Enter the 6-digit code sent to the registered email.

**Layout** (white background):
- Top: Back arrow icon + step indicator ("2/2 단계")
- Headline: "이메일 인증" in `display-md`
- Email pill (`CanvasSoft`, full pill) showing the address the code was sent to
- Sub-text: "위 주소로 전송된 6자리 인증 코드를 입력해주세요." in `body-md` body color
- Large 6-box OTP input row (each box: `text-input` style, square, `display-md` center-aligned)
- Below the boxes: "코드 재전송" (`link-blue`, centered) — disabled with a "N초 후 가능" countdown
  for 30s after each resend; calls `POST /api/v1/auth/resend-code`
- Primary CTA: "확인" (`button-primary`, full-width pill)

**States**:
- Wrong code: red border on active box + `caption` error message
- Resend success: `caption` info message ("인증 코드를 다시 보냈어요."), 30s cooldown starts
- Verified: auto-navigate to Login

---

### 4. Login Screen

**Purpose**: Sign in with email/password or Google.

**Layout** (white background):
- Center logo: "AI-Cane" in `display-lg`
- Form card (`ex-auth-form-card`):
  - Email input
  - Password input
- Primary CTA: "로그인" (`button-primary`, full-width pill)
- Divider "또는"
- Google login (`button-secondary`, full-width pill)
- Bottom link: "계정이 없으신가요? 회원가입" (`link-blue`)

---

### 5. Cane Connect (Onboarding Step 1) — 2026-12-20

**Purpose**: Connect the AI-Cane over BLE. There is no server device registration (the cane talks only to the phone).

**Layout**: The Cane Connect screen (scan → select → 8-digit auth → connected) in onboarding mode:
- Progress indicator: Step 1 of 2 instead of the back button
- Bottom subtle pill "나중에 연결" on every pre-connection state (skips to Guardian)
- When connected, the "돌아가기" button becomes "다음" (to Guardian) and the back button is hidden

---

### 6. Guardian Registration Screen

**Purpose**: Register an emergency contact (guardian).

**Layout** (white background):
- Progress indicator: Step 2 of 2
- Headline: "보호자 등록" in `display-md`
- Sub-text: "SOS가 발생하면 보호자에게 위치가 담긴 알림 메일을 보내요. / 보호자 메일로 받은 인증 코드를 입력하면 등록돼요." in `body-md`
- Form card (`ex-auth-form-card`):
  - Name input (`text-input`) — label: "보호자 이름"
  - Email input (`text-input`, type email, required) — label: "이메일" (no phone number since 2026-12-21).
    The account's own email shows "본인 계정 이메일은 보호자로 등록할 수 없어요." and disables the CTA.
  - After sending the code: notice "<email>로 인증 코드를 보냈어요…", code input (6 digits, number pad),
    "인증 코드 다시 받기" text (disabled with a 60s countdown). Changing the email returns to the first step.
- Primary CTA: "인증 코드 받기" → after sending, "인증하고 등록" (`button-primary`, full-width pill)
- Secondary: "나중에 등록하기" (`button-subtle`, full-width pill)

---

### 7. Destination List Screen

**Purpose**: Main home screen. View, add, and select destinations to navigate.

**Layout** (white background):
- Top bar: "목적지" in `display-sm` + right-side "+" icon button (`icon-button-circular`)
- Empty state (`ex-empty-state-card`, centered):
  - Icon (location pin)
  - "등록된 목적지가 없습니다" in `body-md`
  - "목적지 추가하기" pill (`button-primary`)
- List state: each destination as `card-elevated`:
  - Title in `body-md-strong`
  - Sub-text: targetText in `body-sm` body color
  - Right: "길안내 시작" (`category-button` pill)
  - Swipe-left: Delete action (black band, white trash icon)

---

### 8. Destination Search Screen

**Purpose**: Search for a destination by name and select from results. Entry point for destination registration.

**Layout** (white background):
- Top bar: Back arrow (48dp circle) + "목적지 검색" in `display-sm`
- Search input row (`rounded.pill`, 64dp height, `canvas-soft` background):
  - Left: circle search icon (18dp, gray border)
  - Input: `body-lg`, placeholder "장소 이름을 입력하세요"
  - Right (when text entered): ✕ clear button (48dp circle, white)
- Results list (below search, appears as user types):
  - Each result: `card-elevated` row with place name + address sub-text
  - Tap a result → navigate to Destination Registration Screen

**States**:
- Empty query: hint text "자주 찾는 목적지를 검색해보세요" in `body-md` muted
- No results: `ex-empty-state-card` with "검색 결과가 없습니다"

---

### 9. Destination Registration Screen

**Purpose**: Confirm selected place and add OCR target text + radius before saving.

**Layout** (scrollable, white background):
- Top: Back arrow + selected place name in `display-sm`
- Selected place card (`card-elevated`):
  - Place name in `body-md-strong`
  - Address in `body-sm` muted
- Form:
  - OCR Target input (`text-input`, 64dp) — label: "인식할 텍스트" (예: 103동)
  - Sub-caption: "지팡이 카메라가 이 글자를 보면 도착으로 판단합니다"
  - Radius input (`text-input`, numeric) — label: "도착 인식 반경 (미터)", default: 30
- Primary CTA: "저장하기" (`button-primary`, full-width pill)

---

### 10. Mypage Screen

**Purpose**: View profile, the BLE-connected cane, and guardians.

**Layout**:
- **Top band** — black (`hero-band-dark`), fixed height:
  - Back arrow (48dp circle, `black-elevated` #282828 background, white icon)
  - "마이페이지" label in `body-sm` muted white
  - Avatar circle (60dp, white border 3px) showing name initial + name + email
  - Cane chip ("지팡이 연결됨"/"지팡이 미연결", from BLE state) + Guardian chip (`category-button` style, `black-elevated` background)
- **Scrollable body** — white:
  - Card "내 지팡이" (BLE state, no server devices): connected → "AI-Cane …(address)" + "연결됨 · SOS 수신 가능/확인 중" + "연결 해제" (red text);
    connecting/auth → status text + "이어서 하기"; otherwise "연결된 지팡이가 없어요" + "연결하기" (opens Cane Connect)
  - "추가" button (white pill with black border) in section header
  - Section "보호자": guardian name + email + "인증됨" (green) or red "인증 필요 · SOS 알림을 받지 못해요"
    (red "이메일 미등록" for legacy rows without email) + "이메일" (verified) / "인증하기" (unverified) + "삭제" button.
    Both open the email dialog: email → "인증 코드 받기" → code (+ resend) → "저장"
  - Logout button at bottom: `button-subtle`, full-width pill, red text

---

### 11. Navigation Screen (Active Guidance)

**Purpose**: Real-time navigation screen shown while walking guidance is active.

**Layout** (full-screen, split into two bands):

**Top band** — black (`hero-band-dark`), ~40% height:
- Current action displayed in `display-xl` white, center-aligned
  - e.g., "직진", "좌회전 준비", "좌회전", "도착"
- Below: remaining distance in `body-lg` muted white
  - e.g., "약 120m"

**Bottom band** — white (`hero-band-light`), ~60% height:
- Destination name in `display-sm` ink
- Sub-text: "길안내 중" in `body-sm` body color
- (Removed 2026-12-20) Server device status row — the cane no longer reports to the server; cane state is shown by the BLE status pill
- "길안내 종료" button (`button-secondary`, full-width pill, red text override for danger action)

**Action → visual mapping**:

| action | Top band text | Top band background |
|--------|--------------|-------------------|
| straight | 직진 | `colors.ink` (#000) |
| prepare_left | 좌회전 준비 | `colors.ink` |
| left | 좌회전 | `colors.ink` |
| prepare_right | 우회전 준비 | `colors.ink` |
| right | 우회전 | `colors.ink` |
| arrived | 도착 | `colors.ink` |
| reroute | 경로 재탐색 중 | `colors.black-elevated` (#282828) |

**No map shown.** The screen is intentionally minimal — the cane handles all physical feedback.

---

### 12. Navigation End / Arrival Screen

**Purpose**: Confirm session end after arrived or canceled.

**Layout** (white background, centered):
- Large checkmark icon (black circle, `rounded.full`)
- Headline: "도착했습니다!" or "길안내를 종료했습니다" in `display-md`
- Destination name in `body-lg` body color
- Primary CTA: "홈으로" (`button-primary`, full-width pill)

---

## Navigation Flow

```
Splash
  ├─ (token valid) → Destination List
  └─ (no token)
        ├─ Signup → Email Verification → Login
        └─ Login (direct)
              └─ (first login) → Cane Connect (BLE, skippable) → Guardian Registration
                    └─ Destination List
                          ├─ [아바타] → Mypage → Destination List
                          ├─ [+] → Search → Destination Registration → Destination List
                          └─ [길안내 시작] → Navigation Screen
                                └─ [종료 / 도착] → Navigation End → Destination List
```

---

## Design Constraints

- All primary CTAs: full-width `button-primary` pill (`rounded.pill`, black background)
- All secondary actions: `button-secondary` or `button-subtle` pill
- Touch targets: minimum 48dp height on all interactive elements
- Font substitute for Android: **Pretendard** (700 bold / 500 medium / 400 regular)
- No accent colors beyond black/white/gray palette
- Navigation Screen top band must remain high-contrast black at all times
- Error states: red (`#E53E3E`) border on inputs + `caption` text below. No red fills.
