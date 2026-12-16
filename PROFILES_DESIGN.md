# 프로필 개편 설계안: 네트워크 프로필 + 설정 프리셋

상태: 구현 완료 · 2026-12-16

이름: 사용자에게는 **설정 프리셋**으로 보인다. 코드에서는 `SettingsProfile.KIND_USAGE`, `ProfileKeys.USAGE`로 부른다. 앞선 초안의 "용도 프로필"은 모두 설정 프리셋을 뜻한다.

## 1. 목표

- 지금은 네트워크 프로필 하나에 언어와 Control Deck 관련 몇 개를 뺀 거의 모든 설정(약 100개)이 들어간다. 자유도가 너무 높고, 테마처럼 네트워크와 상관없는 설정도 들어간다.
- 설정을 **무엇에 따라 달라지는가**로 나눈다.

| 분류 | 기준 | 바뀌는 때 |
|---|---|---|
| 네트워크 프로필 | 연결 품질(대역폭, 지연) | 집 Wi-Fi / 외부망 / 모바일 데이터 |
| 설정 프리셋 (신규) | 무엇을 하느냐 | 게임 / 원격 모니터 / 가상 데스크톱 등 |
| 기기 설정 | 이 기기, 주변기기, 취향 | 프로필로 바뀌지 않음 |

- 용도 프로필은 **클라이언트가 소유**한다. 호스트 앱에는 **연결**만 해 두며, 연결은 자동 선택을 위한 지름길이다. 앱이 없어지거나 다른 PC에 접속해도 용도 프로필은 그대로 쓸 수 있다.

## 2. 설정 분류

두 프로필은 **겹치는 설정이 없다**. 그래서 어느 쪽이 우선인지 정하는 규칙이 필요 없다.

### 2.1 네트워크 프로필 (11개)

| 묶음 | 키 |
|---|---|
| 화질, 대역폭 | `list_resolution`, `edit_diy_w_h`, `list_fps`, `custom_refresh_rate`, `seekbar_bitrate_kbps`, `checkbox_auto_bitrate`, `video_format` |
| 지연, 안정성 | `frame_pacing`, `pref_low_latency_frame_balance`, `checkbox_ultra_low_latency`, `checkbox_prevent_packet_loss` |

모바일 데이터 비트레이트, 데이터 사용량 경고, 집 Wi-Fi 목록은 지금처럼 네트워크 설정 화면에 둔다. 프로필에는 넣지 않는다.

### 2.2 설정 프리셋 (34개)

| 묶음 | 키 |
|---|---|
| 화면 위 UI | `checkbox_enable_floating_button`, `seekbar_floating_button_opacity`, `checkbox_show_overlay_zoom_toggle_button`, `checkbox_enable_perf_overlay`, `checkbox_enable_perf_overlay_lite`, `checkbox_enable_perf_overlay_lite_dialog`, `checkbox_enable_perf_overlay_bottom` |
| 화면 구성 | `checkbox_use_virtual_display`, `seekbar_resolution_scale_factor`, `list_video_scale_mode`, `checkbox_remember_zoom_pan` |
| 터치 조작 | `mouse_mode_list`, `checkbox_remember_mouse_mode`, `checkbox_multi_touch_gestures`, `checkbox_absolute_mouse_mode`, `checkbox_mouse_local_cursor` |
| 터치 감도 | `checkbox_enable_touch_sensitivity`, `checkbox_enable_global_touch_sensitivity`, `checkbox_enable_touch_sensitivity_rotation_auto`, `seekbar_touch_sensitivity_opacity_x`, `seekbar_touch_sensitivity_opacity_y`, `seekbar_touchpad_sensitivity_opacity`, `seekbar_touchpad_sensitivity_y_opacity` |
| 컨트롤러 활용 | `checkbox_mouse_emulation`, `analog_scrolling`, `checkbox_gamepad_touchpad_as_mouse`, `list_device_motion` |
| 작업 보조 | `checkbox_smart_clipboard_sync`, `checkbox_smart_clipboard_sync_toast`, `checkbox_enable_sticky_modifier_key_virtual_keyboard` |
| PC 쪽 동작 | `checkbox_enable_sops`, `checkbox_host_audio` |
| Control Deck | `checkbox_enable_crown`, `current_config_id` (사용할 Control Deck 프로필) |

Control Deck은 지금 `GLOBAL_KEYS`로 프로필에서 빠져 있다. 용도 프로필에서는 켜기/끄기와 Control Deck 프로필 선택만 받는다. 버튼 배치는 지금처럼 Control Deck 프로필이 갖는다. 자이로 보조(`gyro_assist_*`)와 `control_deck_back_opens_panel`은 기기 설정으로 남는다.

### 2.3 기기 설정 (프로필 밖)

| 묶음 | 키 |
|---|---|
| 앱 화면 | `list_app_theme`, `list_languages`, `checkbox_resume_without_confirm`, `checkbox_enable_quit_dialog`, `checkbox_disable_warnings`, `checkbox_small_icon_mode`, `checkbox_enable_pip`, `checkbox_enable_post_stream_toast`, `list_deck_veil`, `checkbox_confirm_pc_power`, `checkbox_hide_clipboard_content` |
| 이 기기 화면 | `checkbox_full_screen`, `checkbox_auto_orientation`, `checkbox_auto_invert_video_resolution`, `checkbox_enable_view_top_center`, `checkbox_enforce_display_mode`, `checkbox_enable_fullexdisplay`, `checkbox_enable_hdr`, `checkbox_full_range`, `checkbox_reduce_refresh_rate`, `checkbox_unlock_fps`, 3D 4종 |
| 오디오 | `list_audio_config`, `checkbox_enable_audiofx` |
| 컨트롤러 하드웨어 | `seekbar_deadzone`, `checkbox_multi_controller`, `checkbox_usb_driver`, `checkbox_usb_bind_all`, `checkbox_flip_face_buttons`, `checkbox_gamepad_motion_sensors`, `checkbox_enable_joyconfix`, `checkbox_gamepad_enable_battery_report`, `checkbox_enable_rumble`, `list_device_vibration`, `seekbar_vibrate_fallback_strength` |
| 키보드, 입력 장치 | `checkbox_mouse_nav_buttons`, `checkbox_force_qwerty`, `checkbox_back_as_meta`, `checkbox_right_alt_as_meta`, `checkbox_back_as_guide`, `checkbox_ignore_synth_events`, `checkbox_enable_commit_text`, 게임패드 터치패드 감도·드래그 5종 |
| 가상 키보드 | 투명도, 자동 맞춤, 높이, 너비, 정렬 |
| 트랙패드 속도 단계 | `trackpad_speed_steps` (값을 저장하는 방식이 달라 프리셋에 담을 수 없음) |
| 성능 기록 | `checkbox_enable_perf_logging` |
| 특수 키, 디버그 | 기타 항목 전부 |

## 3. 데이터 구조

`SettingsProfile`을 그대로 쓰고 종류 필드를 하나 더한다. 편집 화면, 저장, 덮어쓰기 구조를 재사용할 수 있다.

```java
public static final int KIND_NETWORK = 0;
public static final int KIND_USAGE = 1;
private int kind;
```

- 종류별로 **허용 키 목록**(`ProfileKeys.NETWORK`, `ProfileKeys.USAGE`)을 둔다. 저장할 때 목록 밖의 키는 버린다(`withoutGlobalKeys`를 일반화).
- 앱 연결은 `ProfilesManager`가 따로 저장한다.

```text
appBindings: Map<String, UUID>
  "<PC uuid>/<앱 uuid>"  → 용도 프로필   (이 PC의 이 앱)
  "*/<앱 이름>"          → 용도 프로필   (모든 PC의 같은 이름 앱)
defaultUsageProfile: UUID 또는 없음
```

- 앱 uuid는 Apollo/Vibepollo가 주는 값이다(`Game.EXTRA_APP_UUID`). uuid가 없는 호스트는 `<PC uuid>/#<appId>`로 대신한다.
- 앱이 사라진 연결은 앱 목록을 받을 때 지우지 않고 그대로 둔다. 다시 생기면 다시 동작한다. 프로필을 지우면 그 프로필로 가는 연결도 함께 지운다.

## 4. 적용 순서

```text
기본 설정  ←  용도 프로필  ←  네트워크 프로필
```

- `OverlaySharedPreferences`를 두 겹으로 쌓는다. 키가 겹치지 않으므로 순서는 결과에 영향이 없다. 순서는 문서상의 약속일 뿐이다.
- 연결 시작 시 용도 프로필 고르는 순서:
  1. 연결할 때 선택 화면에서 고른 것
  2. 이 PC의 이 앱에 연결된 프로필
  3. 모든 PC의 같은 이름 앱에 연결된 프로필
  4. 기본 용도 프로필
  5. 없음 (기본 설정)
- 정해진 프로필은 `Game.EXTRA_USAGE_PROFILE`로 넘긴다. `setSessionProfile`은 네트워크용과 용도용 두 칸으로 나눈다.
- `ServerHelper.createStartIntent`가 가상 디스플레이 여부를 정할 때도 두 프로필을 모두 반영한다. 지금은 네트워크 프리셋만 반영한다.

## 5. 화면

| 위치 | 변경 |
|---|---|
| 프로필 목록 | 위쪽에 "네트워크 / 용도" 전환. 용도 탭에서는 기본 프로필 지정과 연결된 앱 수 표시 |
| 프로필 편집 | 종류별 허용 키만 보인다. 지금의 "기타 설정" 접힘 영역은 같은 종류 안에서만 동작 |
| 앱 목록 길게 누르기 | "용도 프로필" 항목: 프로필 선택, "모든 PC에 적용" 체크, 연결 해제 |
| 앱 카드 | 연결된 앱에 작은 프로필 이름 표시 (선택 사항) |
| 연결할 때 선택 | 네트워크 프로필 아래에 용도 프로필 줄 추가. 앱 연결로 정해진 것이 미리 선택됨 |
| 빠른 메뉴 | "용도: 가상 데스크톱 ▸"로 전환. 즉시 바뀌는 값은 바로 적용하고, 나머지는 "다음 연결부터"로 안내 |
| 설정 화면 | 기기 설정만 남기고, 두 프로필 종류의 설정은 "기본값" 묶음으로 표시 (프로필이 없을 때 쓰이는 값) |

스트리밍 중에 바로 바꿀 수 있는 값: 플로팅 버튼, 성능 오버레이, 확대 전환 버튼, 터치 모드, 터치 감도, Control Deck 켜기/끄기와 프로필, 클립보드 동기화. 가상 디스플레이, 해상도 배율, PC 쪽 동작은 다음 연결부터 적용된다.

## 6. 기존 프로필 옮기기

처음 실행할 때 한 번 실행한다.

1. 기존 프로필은 모두 네트워크 프로필이 된다. 네트워크 연결(`networkMask`)도 그대로 유지한다.
2. 각 프로필에서 용도 키를 꺼낸다. 하나라도 있으면 같은 이름의 용도 프로필을 만들어 옮긴다. 연결과 기본 지정은 없다.
3. 기기 설정 키는 버린다. 기본 설정의 값이 그대로 쓰인다.
4. 버린 키가 있으면 프로필 목록 위에 한 번만 안내를 띄운다: "프로필에서 기기 설정 N개를 정리했습니다".

## 7. 호스트 기능과 겹치지 않게

Vibepollo는 앱마다 가상 디스플레이, 해상도 등을 정할 수 있다. 용도 프로필은 클라이언트에서만 정할 수 있는 값이 중심이다. `checkbox_use_virtual_display`만은 예외로 둔다. 같은 앱(Desktop)을 원격 모니터와 가상 데스크톱 두 용도로 쓰는 경우가 있기 때문이다. 호스트 앱 설정이 가상 디스플레이를 강제하면 호스트 설정이 우선한다.

## 8. 구현 단계

| 단계 | 내용 | 결과 |
|---|---|---|
| 1 | `ProfileKeys` 허용 목록, `kind` 필드, 저장 시 필터, 기존 프로필 옮기기 | 네트워크 프로필이 11개 키로 줄어듦 |
| 2 | 용도 프로필 만들기·편집·기본 지정, 두 겹 덮어쓰기, 시작 시 선택 순서 | 용도 프로필 사용 가능 |
| 3 | 앱 길게 누르기 연결, 연결할 때 선택 화면에 용도 줄 | 앱별 자동 선택 |
| 4 | 빠른 메뉴 전환, 즉시 적용 | 스트리밍 중 전환 |
| 5 | 설정 화면 정리, 문서(DESIGN.md, README) 반영 | 마무리 |

## 9. 정한 것 (2026-12-16)

| 항목 | 결정 |
|---|---|
| 해상도, FPS를 네트워크에 둘지 | 네트워크에 둔다. 대역폭에 직접 영향이 있기 때문이다. 용도별 해상도는 가상 디스플레이와 해상도 배율로 조절한다 |
| 처음 제공할 설정 프리셋 | 빈 상태로 시작한다. 견본 프리셋 버튼은 없앴다(12-16) |
| `list_device_motion`(기기 자이로) 위치 | 용도. 게임에서만 쓰기 때문이다 |
| `checkbox_host_audio` 위치 | 용도. 원격 모니터일 때 PC 스피커로 듣는 경우가 많다 |

## 10. 구현 메모 (2단계)

- 프로필 화면 위에 "네트워크 프로필 / 설정 프리셋" 전환. 프리셋 목록은 한 묶음이고, 별 표시가 기본 프리셋이다.
- 편집 화면은 종류별 허용 키만 보인다. 프리셋의 Control Deck 프로필은 편집 화면에서만 쓰는 `preset_deck_config`(문자열) 줄로 고르고, 저장할 때 `current_config_id`(숫자)로 바꾼다.
- 연결 시작: `Game.EXTRA_SETTINGS_PRESET`(uuid, 빈 문자열은 없음)이 있으면 그것, 없으면 기본 프리셋. 3단계에서 앱 연결과 연결할 때 선택이 이 값을 채운다.
- Control Deck 프로필은 스트림 시작 때 한 번만 프리셋 값으로 고른다. 그 뒤 직접 바꾼 프로필은 그대로 유지된다.
- 스트리밍 중 "기억" 설정(마우스 모드 등)은 그 값을 가진 프로필이나 프리셋에 저장된다.

## 11. 구현 메모 (3단계)

- 앱 목록에서 길게 누르기 → "설정 프리셋: …" 항목. 고른 프리셋과 "모든 PC의 '앱 이름' 앱에 적용"을 저장한다. 아무것도 고르지 않으면 기본 프리셋을 따른다.
- 연결은 `profiles.json`의 `appPresets`에 저장된다. 키는 `<PC uuid>/<앱 uuid>`(uuid가 없으면 `#<appId>`) 또는 `*/<앱 이름>`이다. 프리셋을 지우면 그 프리셋으로 가는 연결도 지운다.
- `ServerHelper.createStartIntent`가 앱의 프리셋을 정해 `Game.EXTRA_SETTINGS_PRESET`으로 넘긴다. 가상 디스플레이 여부도 이 프리셋을 반영한다(`ServerHelper.usesVirtualDisplay`). 앱 메뉴의 "가상 디스플레이에서 시작 / 기본 디스플레이에서 시작"도 같은 기준이다.
- 연결할 때 선택 창(네트워크 프로필이 여럿일 때)에 "설정 프리셋: …" 줄이 생긴다. 바꾸면 자동 연결 카운트다운이 멈춘다.

## 12. 구현 메모 (4단계)

- 빠른 메뉴 제목줄 오른쪽에 "프리셋: … ›" 칩. 폰에서 메뉴 높이가 늘지 않도록 줄을 따로 두지 않았다. 설정 프리셋이 하나도 없으면 보이지 않는다.
- 바로 적용: 플로팅 버튼, 확대 전환 버튼, 성능 오버레이 켜기/끄기, 터치 모드와 터치 배율·트랙패드 속도, 멀티터치 제스처, 원격 데스크톱 마우스 모드, 게임패드 터치패드, 클립보드 동기화, 보조 키 고정, Control Deck 켜기/끄기와 프로필.
- 다음 연결부터: 가상 디스플레이, 해상도 배율, 화면 맞춤, 게임 설정 최적화, PC 소리, 기기 모션 센서, 컨트롤러 마우스·스크롤, 로컬 커서, 플로팅 버튼 투명도, 확대/이동 기억, 성능 오버레이 모양. 이 중 하나라도 바뀌면 "일부 설정은 다음 연결부터" 안내가 뜬다.
- 스트리밍 중 전환은 그 스트림에만 적용된다. 앱 연결과 기본 프리셋은 바뀌지 않는다. Control Deck 켜기/끄기도 설정 화면 값으로 저장하지 않는다.

## 13. 구현 메모 (5단계)

- 설정 화면은 묶음을 옮기지 않았다. 카테고리 구조를 바꾸면 편집 화면, 검색, 고급 설정 접기가 함께 흔들린다. 대신 두 가지를 더했다.
  - 맨 위 "프로필" 카드: 세 묶음 설명, 네트워크 프로필·설정 프리셋 개수와 기본 프리셋. 누르면 프로필 화면.
  - 기본 프리셋이 정하는 항목 아래에 "스트리밍에는 기본 프리셋(이름) 값이 우선합니다". 앱 연결로 다른 프리셋이 쓰일 수 있어 기본 프리셋 기준으로만 적는다.
- DESIGN.md: 세그먼트 색, 빠른 메뉴 프리셋 칩, 설정 화면 프리셋 안내. README(한국어·영어): 설정 프리셋 항목과 제한 사항 문구.

## 14. 화면 나누기 (2026-12-16, 사용자 요청)

- 네트워크 프로필과 설정 프리셋을 한 화면의 탭으로 두지 않고 따로 연다.
  - 네트워크 프로필: PC·앱 목록 머리의 "네트워크" 버튼(프로필을 쓰지 않을 때 표시, 쓰면 프로필 이름). 화면 제목 "네트워크 프로필".
  - 설정 프리셋: 설정 맨 위 "설정 프리셋 → 설정 프리셋 관리". 화면 제목 "설정 프리셋". 앱의 "프리셋 만들기"도 이 화면으로 간다.
- 한 번만 뜨는 프로필 정리 안내는 네트워크 프로필 화면에서만 띄운다.

## 15. 앱 연결로만 정하기 (2026-12-16, 사용자 결정)

- 설정 프리셋은 앱 목록의 앱 ⋮ → 설정 프리셋에서만 정한다. 정하지 않은 앱은 기본 프리셋을 쓴다.
- 빠른 메뉴의 프리셋 칩과 스트리밍 중 전환(12절)을 뺐다. 연결할 때 선택 화면의 프리셋 줄(11절)도 뺐다.

## 16. 기본 프리셋 없앰 (2026-12-16, 사용자 결정)

- 기본 프리셋을 없앴다. 프리셋을 연결하지 않은 앱은 전역 설정(설정 화면의 값)을 따른다. 저장된 `defaultPresetId`는 읽지도 쓰지도 않는다.
- 프리셋 목록의 별 표시와 "기본 프리셋으로 지정" 메뉴, 설정 항목 아래의 "기본 프리셋 값이 우선" 줄을 뺐다.
- 앱 연결 팝업의 첫 선택지는 "전역 설정"이다.
- 견본 프리셋은 만들지 않는다. 버튼도 없앴다(12-16).
- 편집 화면: 라이트 테마에서 저장(✓)이 보이지 않아 강조색으로 칠했다. 바뀐 내용이 있는데 뒤로 가면 저장 / 저장 안 함 / 취소를 묻는다. 이름 입력 팝업은 Control Deck 프로필 이름 팝업과 같은 모양이다.

## 17. 앱 연결 팝업 다시 그림 (2026-12-16, 사용자 결정)
- 라디오 버튼 + 저장 대신, 흰 카드 목록에서 줄을 누르면 ✓가 옮겨지고 바로 저장된다. 버튼은 닫기 하나.
- 첫 줄 "전역 설정", 이어서 프리셋들. 태블릿은 둘째 줄(설정 N개 / 프리셋 없이 설정 화면의 값)을 보이고, 폰은 한 줄에 두 개씩, 둘째 줄 없이.
- "모든 PC의 'X' 앱에 적용" 체크박스를 "적용 범위" 세그먼트(이 PC에서만 / 모든 PC의 같은 이름 앱)로 바꿨다. 전역 설정을 고르면 흐리게.
- 프리셋 목록만 스크롤된다. 적용 범위, "설정 프리셋 관리" 바로가기, 닫기는 항상 보인다.
- 열 때 연결된 프리셋이 보이도록 스크롤한다.
