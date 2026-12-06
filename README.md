# poby Android 핵심 로직

poby는 참고 사진을 기준으로 구도와 자세를 맞추도록 돕는 촬영 앱입니다. 이 저장소에는 가이드 메타데이터 계산, 실시간 촬영 가이드, 자동 촬영 후보 선정을 담당하는 Kotlin/JVM 라이브러리가 들어 있습니다.

## 원본 앱에서의 위치

| 원본 앱 모듈 | 역할 |
| --- | --- |
| `:app` | 앱 진입점, 화면 이동, 기능별 의존성 연결 |
| `:feature:camera`, `:core:camera` | 촬영 화면과 카메라 입력, 촬영 상태 관리 |
| `:core:vision` | 사진과 카메라 프레임을 분석해 가이드 판정에 사용할 관측값 생성 |
| `:core:domain` | 가이드 모델, 메타데이터 계산, 실시간 비교와 판정 |
| `:feature:guide`, `:feature:explore`, `:feature:gallery` | 가이드 등록과 탐색, 촬영 결과 관리 |

이 저장소는 `:core:domain`과 `:feature:camera`에서 계산·판정에 필요한 코드를 하나의 JVM 모듈로 구성합니다. 카메라 프레임과 센서 관측값은 호출자가 공급하며, 결과를 화면에 표시하거나 사진으로 저장하는 일도 호출자가 맡습니다.

## 소스 구조

아래 경로는 `src/main/kotlin/com/poseby/poby/`를 기준으로 합니다.

| 경로 | 책임 | 읽기 시작할 파일 |
| --- | --- | --- |
| `core/domain/entities` | 가이드 식별 정보, 카테고리, 화면 비율, 피사체 영역 | `Guide.kt` |
| `core/domain/livetemplate/extraction` | 피사체, 자세, 촬영 기하 관측값을 가이드 메타데이터로 변환 | `TemplateMetadataEstimator.kt` |
| `core/domain/livetemplate/guidance` | 실시간 관측값 비교, 필드별 판정과 안내, 분석 세션 상태 관리 | `RealtimeGuidanceEvaluator.kt`, `LiveTemplateGuidanceController.kt` |
| `feature/camera/domain` | 품질과 구도에 따라 후보를 거르고 최종 결과의 순서를 결정 | `AutoCaptureCollectionPolicy.kt`, `AutoCaptureFinalSelection.kt` |
| `feature/camera/data` | 자동 촬영 중 품질 분석을 수행할 시점 결정 | `AutoCaptureQualityWorkGate.kt` |

## 촬영 가이드에서 후보 선정까지

1. `TemplateMetadataEstimator.estimate`는 `TemplateExtractionObservations`에서 가이드 메타데이터를 계산합니다.
2. `RealtimeGuidanceEvaluator.evaluate`는 `LiveTemplate`과 `RealtimeGuidanceObservation`을 비교해 필드별 상태와 안내를 담은 `GuidanceEvaluation`을 반환합니다. 여러 프레임에 걸쳐 가이드를 갱신할 때는 `LiveTemplateGuidanceController`가 분석 세션을 관리합니다.
3. `AutoCaptureCollectionPolicy`는 후보별 탈락 사유를 판단합니다. `AutoCaptureFinalSelection.select`는 후보 목록을 평가해 순위가 매겨진 결과를 반환합니다.

## 빌드와 테스트

JDK 17과 저장소의 Gradle 래퍼를 사용합니다. 첫 실행에는 Gradle과 의존성을 내려받을 네트워크 연결이 필요합니다.

```sh
./gradlew assemble
./gradlew test
```

테스트는 `src/test/kotlin`, 공통 입력은 `src/testFixtures/kotlin`에 있습니다. 기준 커밋의 `rollComparison_wrapsFullTurnAndIncludesToleranceBoundary` 테스트는 350° 입력에 대해 매칭을 기대하지만, 같은 커밋의 판정 로직은 ±180° 범위 밖의 값을 제외합니다. 현재 이 테스트 1건이 실패합니다. `assemble`은 라이브러리를 빌드하고 `test`는 단위 테스트를 실행합니다.

## 분리 범위와 출처

앱 UI, 카메라·센서 연결, 이미지 저장·수집·전송, Amplitude·Firebase 연동과 운영 설정은 분리 대상에서 제외했습니다. 소스 기준은 Android `demo`의 커밋 `5a615ac83c9b077e8347cd3ab198ef9cc5866c15`입니다.
