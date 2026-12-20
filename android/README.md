# WocaNav (Android) cho Xiaomi Smart Band 10

WocaNav đọc thông báo chỉ đường của Google Maps, kết hợp GPS, giới hạn tốc độ và camera,
rồi gửi trạng thái sang app Vela `com.wocami.wocanav` trên vòng. Điện thoại không tự tính tuyến.

## Thiết lập lần đầu

**Hướng dẫn** tự mở cho đến khi bạn chọn **Xong**, **Bắt đầu dẫn đường** hoặc **Bỏ qua**.
Chạm số bước để chuyển nhanh. Trên **Trang chủ**, nút **Hướng dẫn** mở lại từ đầu,
còn dải màu vàng đưa bạn đến bước đầu tiên còn thiếu.

1. Nhập file nhật ký .zip của Mi Fitness hoặc dán khóa. Giữ file và khóa ở nơi riêng tư.
2. Ghép đôi Bluetooth, gỡ hoặc buộc dừng Mi Fitness, chọn vòng và kết nối.
3. Nhấn **Cài / cập nhật** nếu ứng dụng **Chỉ đường** còn thiếu hoặc đã cũ. Chờ vòng xác nhận sau khi gửi đủ 100%.
4. Nhấn **Cấp tất cả quyền còn thiếu** rồi mở từng cài đặt đặc biệt. Trên HyperOS / MIUI,
   tự đánh dấu **Đã bật?** sau khi chỉnh tự khởi động và pin. WocaNav không đọc được hai cài đặt này.
5. Xem gợi ý tiết kiệm pin trên vòng, kiểm tra kết quả rồi nhấn **Bắt đầu dẫn đường**.

Bản debug hỗ trợ `adb shell am start -n com.wocami.wocanav/.MainActivity --ez guide true`.

## Thông báo và cuộc gọi

WocaNav gửi trực tiếp đến giao diện thông báo của vòng qua lệnh Xiaomi loại 7. Không cần Mi Fitness
hay app Vela cho tính năng này. Khi đã có quyền Thiết bị ở gần và khóa vòng, chế độ giữ kết nối
mặc định khởi động lúc mở ứng dụng và sau khi khởi động điện thoại. Chế độ này không dùng GPS.

1. Trong **Trang chủ**, bật quyền đọc thông báo. Trong **Cài đặt**, chọn ứng dụng được gửi lên vòng.
   Mặc định gồm Zalo, ứng dụng SMS mặc định, Google Messages và Messenger. Tin đến khi mất kết nối
   sẽ bị bỏ qua. Khi đang dẫn đường, mặc định chỉ cuộc gọi được báo trên vòng.
2. Bật **Báo cuộc gọi đến** để theo dõi cuộc gọi di động. Quyền nhật ký cuộc gọi cho phép nhận số
   khi đổ chuông nếu Android cho phép. WocaNav không truy vấn lịch sử cuộc gọi. Quyền danh bạ dùng để
   tra tên từ số. Nếu thiếu dữ liệu, ứng dụng dùng thông tin do trình gọi điện hiển thị hoặc “Cuộc gọi đến”.
3. Bật **Từ chối cuộc gọi từ vòng** để từ chối cuộc gọi di động. Android có thể chặn tắt chuông
   với ứng dụng không giữ vai trò gọi điện mặc định. Các nút trên vòng không điều khiển cuộc gọi Zalo hay cuộc gọi thử.

Sau khi vòng đã xác thực, chạy từng lệnh trong `adb shell` với bản debug.

```sh
am start -n com.wocami.wocanav/.MainActivity --es testNotify 'Tin nhắn thử'
am start -n com.wocami.wocanav/.MainActivity --ez testCall true
am start -n com.wocami.wocanav/.MainActivity --ez testCallEnd true
logcat -s WocaNav
```

## Dẫn đường

### Nhận địa điểm từ Google Maps

Trong Google Maps, chọn địa điểm hoặc tuyến đường rồi nhấn **Chia sẻ → WocaNav**.
Kiểm tra điểm đến, nhấn **Bắt đầu dẫn đường** và chờ vòng xác thực. WocaNav mở Google Maps
với [chế độ xe máy](https://developer.android.com/guide/components/google-maps-intents) (`mode=l`).
Kiểm tra biểu tượng xe máy trong Maps. Google Maps dẫn từ vị trí hiện tại đến điểm cuối.
Nếu có điểm dừng trung gian, bảng xác nhận sẽ báo các điểm này bị bỏ qua.
Khoảng cách trong bảng là đường thẳng, chỉ hiện khi có cả tọa độ điểm đến và vị trí gần đây.

Ứng dụng nhận văn bản, `geo:`, `maps.app.goo.gl`, `goo.gl/maps` và `www.google.com/maps`.
Liên kết ngắn cần mạng. Nếu không mở rộng được, WocaNav dùng tên và địa chỉ kèm theo nếu có.
**Trang chủ** lưu tối đa 10 điểm gần đây trên điện thoại, gồm cả điểm đã chia sẻ dù hủy dẫn đường.
Nhấn giữ một điểm để đặt làm **Nhà** hoặc **Công ty**. Có thể nhập nơi đến rồi nhấn Tìm kiếm
hoặc chọn **Trạm xăng** để tìm “cây xăng”.

Thử trên bản debug bằng PowerShell. Hai lệnh đầu mở bảng xác nhận. Lệnh `shareText`
ghi kết quả phân tích vào logcat và tự bắt đầu nếu đã thiết lập xong.

```powershell
$adb='adb'
$main='com.wocami.wocanav/.MainActivity'
& $adb shell "am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'Hồ Gươm https://www.google.com/maps/@21.0288,105.8522,17z' -p com.wocami.wocanav"
& $adb shell "am start -a android.intent.action.VIEW -d 'geo:0,0?q=21.0288,105.8522' -p com.wocami.wocanav"
& $adb shell "am start -n $main --es shareText 'https://www.google.com/maps/dir//Ga+Ha+Noi/21.0288,105.8522/'"
& $adb logcat -s WocaNav
```

### Thiết lập và dẫn đường thủ công

1. Trong **Trang chủ**, cấp quyền Thiết bị ở gần, vị trí chính xác và thông báo. Bật quyền đọc
   thông báo cho WocaNav, bật GPS và cho phép ứng dụng chạy khi tắt màn hình.
2. Mở **Kỹ thuật** để lưu khóa và chọn Band 10 đã ghép đôi. Nếu cần, kết nối và cài app Vela như bên dưới.
3. Trong Google Maps hãy chọn chế độ Xe máy (biểu tượng xe máy) trước khi bắt đầu.
   Nhấn **Bắt đầu**. Khi chưa có tuyến, vòng nhận tốc độ và cảnh báo theo GPS. Bắt đầu dẫn đường
   trong Google Maps để thêm chỉ dẫn. Nhấn **Dừng** để dừng dẫn đường. Nếu bật giữ kết nối,
   vòng vẫn nhận thông báo. Chọn **Ngắt** trong **Kỹ thuật** để ngắt kết nối tạm thời.
   Khi mất kết nối, dịch vụ tự thử lại sau 2, 5, 10 rồi 30 giây mỗi lần. WocaNav không thể tự dừng
   Mi Fitness hoặc dịch vụ Xiaomi đang giữ vòng.
4. Trong **Cài đặt**, chọn khoảng cách rung đầu tiên (mặc định 500 m, tiếp theo là 150 m).
   Trong **Tốc độ & Camera**, OpenStreetMap và NavBridge mặc định bật. Vietmap và Waze mặc định tắt,
   chỉ dùng cá nhân. Khi chưa có camera ở lần mở đầu tiên, ứng dụng chờ mạng không tính phí để tải.
   Ứng dụng tự cập nhật hằng tuần khi có mạng không tính phí và pin không yếu. **Cập nhật ngay** tải
   các nguồn đang bật bằng kết nối hiện tại. Nếu tải lỗi, dữ liệu đã lưu của nguồn đó vẫn dùng được.
   Trên bản debug, dùng `adb shell am start -n com.wocami.wocanav/.MainActivity --ez updateCameras true`.

Khi phản chiếu Google Maps, ứng dụng gửi vùng tọa độ của ô 0,02° tại vị trí GPS và các ô phía trước
đến Overpass. Khi bắt đầu hoặc đổi tuyến Woca Maps, ứng dụng tải trước các ô dọc tuyến, trong phạm vi
khoảng 40 m mỗi bên. Mỗi yêu cầu lấy đường, giới hạn tốc độ và điểm cảnh báo từ
[OpenStreetMap](https://www.openstreetmap.org/copyright). Mỗi ô lưu 30 ngày. Khi mất mạng, dùng dữ liệu đã có.
Không xác định được đường thì để trống giới hạn. Mức ước tính chưa được kiểm chứng, hãy theo biển báo.
Không có hướng GPS thì không cảnh báo camera. Nhật ký có thể chứa vị trí, tên đường và thời gian đến.

## Cảnh báo đường

Trong **Cài đặt → Tốc độ → Cảnh báo đường**, cả ba loại đều bật mặc định.
**Chỉ rung, không đọc** tắt giọng nói cho ba loại này, vẫn giữ chỉ dẫn rẽ và cảnh báo tốc độ.

- Đèn giao thông báo trước 150 m, tăng lên 200 m từ 40 km/h. Vòng rung một lần.
- Đường sắt báo trước 300 m. Vòng rung hai lần.
- Gờ giảm tốc báo trước 100 m khi đi từ 25 km/h. Vòng rung một lần.

Trên tuyến Woca Maps đang mô phỏng, dùng lệnh sau để đặt một điểm cách 300 m.
Thay `light` bằng `rail` hoặc `bump` để thử hai loại còn lại.

```powershell
adb shell am start -n com.wocami.wocanav/.MainActivity --es simHazard light
```

## Xe máy và giọng nói

Trong **Cài đặt → Loại xe**, chọn **Mô tô (trên 50 cc)** (mặc định) hoặc **Xe gắn máy (đến 50 cc)**.
Ngưỡng cảnh báo dùng chung cho vòng và giọng nói, mặc định khi tốc độ vượt giới hạn cộng 3 km/h.
Có thể đổi phần cộng thêm thành 0 hoặc 5 km/h. Đây là tùy chọn cảnh báo. Luôn đi theo biển báo.

- Theo [Thông tư 38/2024/TT-BGTVT, Điều 4, 6 và 7, bản hợp nhất](https://congbaocdn.chinhphu.vn/180507251028987904/2026/9/29/470578-1790671323_v1_1790672463_signed.pdf#page=4),
  khi thiếu biển tốc độ, mô tô trong khu đông dân cư dùng mức 60 km/h trên đường đôi hoặc đường
  một chiều có ít nhất hai làn xe cơ giới, 50 km/h trên đường còn lại. Ngoài khu đông dân cư
  hai mức tương ứng là 70 và 60 km/h. Xe gắn máy tối đa 40 km/h.
- WocaNav dùng `dual_carriageway=yes` hoặc một chiều có ít nhất hai làn. Ứng dụng không tải đa giác
  khu dân cư. Nếu thiếu thẻ phân vùng rõ ràng, ứng dụng coi là trong khu đông dân cư.
  Ưu tiên `maxspeed:motorcycle`, tiếp đến `maxspeed:conditional` chỉ có điều kiện motorcycle,
  rồi `maxspeed`. Ứng dụng áp trần theo bảng trên để tránh dùng nhầm tốc độ ô tô. Mức suy ra từ loại
  đường hoặc bị hạ từ thẻ chung được ghi là ước tính. Khi nâng cấp, dữ liệu đường cũ vẫn dùng được
  ngoại tuyến và sẽ được tải lại. Nhập lại camera để cập nhật trường tốc độ nếu nguồn có cung cấp.
- Với `highway=motorway`, ứng dụng bỏ giới hạn và gửi cảnh báo cấm xe máy theo
  [khoản 3 Điều 25 Luật 36/2024/QH15](https://xaydungchinhsach.chinhphu.vn/toan-van-luat-trat-tu-an-toan-giao-thong-duong-bo-119240909105718285.htm).
  Đường song song, cầu vượt hoặc GPS sai có thể gây nhận nhầm đường.
- Mặc định đọc camera ở 500 m, cảnh báo cao tốc khi đi vào và vượt tốc độ sau 3 giây
  (tối thiểu 30 giây giữa hai lần). Đọc ở 150 m, đọc giới hạn mới sau 5 giây ổn định,
  cảnh báo vượt mức ước tính và chỉ đọc qua Bluetooth đều mặc định tắt.
  Mốc đọc 500 m độc lập với mốc rung tùy chỉnh. Giọng nói dùng âm lượng chỉ đường của hệ thống.
  Nếu chưa có giọng tiếng Việt, mở cài đặt TTS từ **Cài đặt → Cảnh báo bằng giọng nói**.

## Bản đồ trên vòng

Trong **Cài đặt → Bản đồ**, **Hiện bản đồ trên vòng** mặc định bật. **Tự động** dùng giao diện tối từ
18 giờ đến trước 6 giờ theo giờ điện thoại. Khi có vị trí và đã gửi trạng thái dẫn đường hoặc lái xe,
điện thoại dùng MapLibre Native để dựng ảnh JPEG 212 × 520 px. Vòng v0.3 tự vẽ mũi tên.
Mô phỏng có đường màu xanh viền trắng. Google Maps chỉ cung cấp thông báo nên không có đường vẽ sẵn.

Khi bản đồ bật, điện thoại tải các ô quanh vị trí từ OpenFreeMap và dùng bộ nhớ đệm khoảng 100 MiB.
Hai giao diện là [Positron](https://tiles.openfreemap.org/styles/positron) và
[Dark](https://tiles.openfreemap.org/styles/dark). Nguồn bản đồ gồm [OpenFreeMap](https://openfreemap.org),
© [OpenMapTiles](https://openmaptiles.org) và dữ liệu © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright).

Trên 5 km/h, mỗi vị trí GPS mới có thể tạo một ảnh (khoảng 1 Hz). Khi bận dựng hoặc gửi,
ứng dụng giữ vị trí mới nhất. Ở tốc độ thấp, ảnh cập nhật sau 5 giây hoặc khi đi hơn 12 m hay
đổi hướng hơn 12°. Tâm ảnh được dự báo theo hướng đi với quãng đường bằng vận tốc nhân
(độ trễ + 0,3 giây), tối đa 40 m. Mô phỏng cũng xoay dần trước chỗ rẽ và trừ quãng đường dự báo
khỏi khoảng cách đến chỗ rẽ. Google Maps giữ nguyên số liệu của Google. Tin dẫn đường được ưu tiên giữa
các phần ảnh. Điện thoại tạm ngừng ảnh trong lúc báo cuộc gọi hoặc chờ thông báo đã chuyển được xóa
trên điện thoại hay vòng. Vì không có tín hiệu báo lúc màn hình thông báo tự đóng, ảnh có thể tạm
ngừng lâu hơn thời gian hiển thị. Thông báo thử không có mã Android nên tạm ngừng ảnh trong 10 giây.

## Mô phỏng trên bản debug

Cấp quyền Thiết bị ở gần hoặc bật GPS và cấp vị trí chính xác trước. Không cần Google Maps hay vòng
để xem trước. Các lệnh PowerShell sau chạy riêng từng dòng tùy thao tác cần thử.

```powershell
$adb='adb'
& $adb shell am start -n com.wocami.wocanav/.MainActivity --ez simulate true
# Thử light, dark hoặc auto, có thể đổi ngay khi đang mô phỏng
& $adb shell am start -n com.wocami.wocanav/.MainActivity --es mapTheme dark
& $adb logcat -s WocaNav
# Ctrl+C để thoát logcat. Trở về GPS và Google Maps thật
& $adb shell am start -n com.wocami.wocanav/.MainActivity --ez simulate false
# Dừng hoặc khởi động dịch vụ
& $adb shell am start -n com.wocami.wocanav/.MainActivity --ez stop true
& $adb shell am start -n com.wocami.wocanav/.MainActivity --ez start true
```

Mô phỏng tự khởi động dịch vụ, đi khoảng 3 km tại Hà Nội với vận tốc 40 km/h, có một camera giả
trong bộ nhớ. Chỉ đọc ô đã lưu, nếu thiếu dùng mức ước tính 50 km/h cho mô tô hoặc 40 km/h cho xe gắn máy. Tại điểm cuối mô phỏng giữ trạng thái
đến nơi cho đến khi tắt hoặc chạy lại. Dòng “Mô phỏng” là bản xem trước, “Đã gửi” ghi nhận lệnh 20/8.
Bản debug ghi các trường thông báo Maps ở mức debug một lần cho mỗi thông báo mới.
Tham số `mapTheme` có hiệu lực đến khi chọn lại giao diện trong cài đặt hoặc tiến trình kết thúc.
Khi có vòng, tìm `Bản đồ id=` trong logcat để xem số byte JPEG, số phần, thời gian dựng ảnh và thời
gian từ lúc gửi phần đầu đến lúc ghi xong phần cuối ra liên kết. Đây là thời gian phía điện thoại.

### Thử ACK, giọng đọc và giới hạn bằng ADB

Chạy từng lệnh trong PowerShell sau khi cài bản debug. Bật bản đồ, kết nối vòng đã cài WocaNav v0.4 trở lên
để thử ảnh. Các lệnh thử giọng nói và dữ liệu mô phỏng có thể dùng khi chưa kết nối vòng.

```powershell
$adb='adb'
$main='com.wocami.wocanav/.MainActivity'
& $adb shell "am start -n $main --es say 'Thử giọng đọc tiếng Việt'"
& $adb shell am start -n $main --ez simulate true --ez rideTest true
& $adb logcat -v time -s WocaNav
# Sau khi xem log, Ctrl+C rồi dừng mô phỏng và dịch vụ
& $adb shell am start -n $main --ez stop true
```

- **Ảnh** — xem **Kỹ thuật** và dòng `trễ tổng=` khi có ACK. Độ trễ tính từ lúc nhận vị trí
  trên điện thoại đến lúc nhận ACK cùng ID, bao gồm cả đường về. Thời gian vẽ, gửi và xử lý trên
  vòng có thể chồng nhau. Dùng trung vị tối đa 11 mẫu gần nhất. Khi chưa có mẫu, dùng 1.000 ms
  và ghi cảnh báo một lần sau 30 giây. ACK không chặn ảnh tiếp theo.
- **Giọng nói** — tìm `TTS:`. Camera giả ở gần mốc 500 m sau khoảng 12 giây và 150 m sau khoảng 43 giây.
  Bật tùy chọn 150 m trước khi chạy lại. Thử bật chế độ chỉ Bluetooth rồi ngắt hoặc kết nối tai nghe.
- **Xe máy** — `rideTest` chỉ hoạt động với mô phỏng debug, tốc độ 40 km/h. Sáu giây đầu giới hạn là
  50 hoặc 40 theo loại xe. Từ giây 6, giới hạn 35 nên ngưỡng +3 bật `over` và đọc sau 3 giây,
  còn +5 không bật. Từ giây 16 đến trước giây 22 có `alert` và `limit:null`. Sau đó mức chung
  80 được hạ về 50 hoặc 40 với `est:true`. Bỏ `rideTest` để quay về tuyến mô phỏng dùng ô đã lưu.
  Với Maps thật, xem `Maps category=… channel=…`. Các trường này có thể không cho biết loại xe.

### Đường phản hồi Interconnect

Theo [protobuf của AstroBox](https://github.com/AstralSightStudios/AstroBox-NG-Module-Pb/blob/03a92010056dd41af114f6f46fd612104b27bd7b/protos/xiaomi/wear_thirdparty_app.proto#L9-L42)
và [mã xử lý Xiaomi](https://github.com/AstralSightStudios/AstroBox-NG-Module-Core/blob/3e746fc2dc04975b3d119fa743273761273e6fc2/src/device/xiaomi/components/thirdparty_app.rs#L67-L120),
20/6 hỏi trạng thái ứng dụng điện thoại. WocaNav trả lời 20/7 với gói và dấu vân tay của app,
trạng thái CONNECTED (1). Ứng dụng cũng [chủ động đồng bộ khi kết nối lại](https://github.com/AstralSightStudios/AstroBox-NG-Module-PluginSystem/blob/c839b32890a1fac60b478a7e63b6840d09ed58a0/src/interconnect_link.rs#L199-L245)
khi đã biết dấu vân tay. Chiều đi vẫn là 20/8. Chiều về 20/9 có nội dung tại trường 22 → 9 → 2,
được chuyển vào `RpkClient.onMessage`. Cần kiểm tra trên vòng thật xem có 20/9 sau khi báo CONNECTED hay không.

## Cấu trúc

| File | Vai trò |
|---|---|
| `protocol/SppPackets.kt` | Khung gói V1 (`ba dc fe … ef`) và V2 (`a5 a5`, CRC-16/ARC) |
| `protocol/XiaomiCrypto.kt` | Sinh khóa phiên (HMAC-SHA256, nhãn `miwear-auth`), AES-CTR, AES-CCM tự viết |
| `protocol/XiaomiCommands.kt` | Protobuf: lệnh auth 26/27, thông tin máy |
| `protocol/NotificationProtocol.kt` | Gửi, xóa thông báo và cuộc gọi, đọc phản hồi loại 7 |
| `MapsListener.kt`, `AlertSettings.kt`, `BandAlerts.kt`, `PhoneCalls.kt` | Đọc, lọc và chuyển thông báo, theo dõi và điều khiển cuộc gọi |
| `protocol/BandSession.kt` | Máy trạng thái: version → session V2 → nonce → kiểm tra HMAC → confirm |
| `protocol/V2Sender.kt` | Giới hạn khung chờ ACK và gửi lại từ số thứ tự NACK |
| `protocol/RpkProtocol.kt`, `protocol/RpkClient.kt` | Đọc manifest, liệt kê, cài, xóa và nhắn tin cho app Vela |
| `band/BandConnection.kt` | Socket RFCOMM, UUID `00001101-…` |
| `band/AuthKeyStore.kt` | Đọc `encryptKey` từ zip log Mi Fitness; lưu khóa bằng Android Keystore |
| `ProtocolTest.kt` | Kiểm thử CRC, khung gói, mã hóa, bắt tay, gửi tin và tải RPK với vòng giả |

## Môi trường trên máy tính này

- JDK 17: `D:\Android\jdk17`
- Android SDK: `D:\Android\Sdk`
- Gradle 8.11.1 (qua `gradlew`)
- Máy ảo `WocaNav_API35`: Android 15, x86_64, RAM 2 GB, đặt ở `D:\Android\avd`, tăng tốc bằng WHPX.

Trước `preBuild`, tác vụ `copyBandApp` chọn file `../band-app/dist/com.wocami.wocanav.release.*.rpk`
có `versionName` cao nhất theo từng thành phần số (0.5.10 mới hơn 0.5.9), ưu tiên
`versionCode` cao hơn khi trùng phiên bản, và chép vào `app/src/main/assets/band/chiduong.rpk`.
Nếu thiếu bản phát hành, Gradle cảnh báo và bỏ qua bước sao chép.

```powershell
$env:JAVA_HOME='D:\Android\jdk17'; .\gradlew.bat testDebugUnitTest assembleDebug
```

```powershell
D:\Android\Sdk\emulator\emulator.exe -avd WocaNav_API35
```

Máy ảo không có Bluetooth thật, nên chỉ dùng để xem giao diện.

## Thử trên POCO và Band 10 thật

1. Trên điện thoại, bật Tùy chọn nhà phát triển và Gỡ lỗi USB, cắm vào máy tính, rồi cài app:
   `adb install -r D:\WocaMi\android\app\build\outputs\apk\debug\app-debug.apk`.
   Cũng có thể chép file APK sang điện thoại rồi mở để cài.
2. Vòng phải đang được ghép đôi Bluetooth với điện thoại.
3. Vòng chỉ nhận một kết nối. Nếu mở kết nối thất bại, kiểm tra ứng dụng hoặc dịch vụ Xiaomi khác đang giữ vòng.
4. Mở WocaNav, cấp quyền "Thiết bị ở gần", vào **Kỹ thuật**, rồi nhập khóa bằng "Chọn file log Mi Fitness" (file `.zip`)
   hoặc dán 32 ký tự.
5. Bấm "Làm mới", chọn vòng, rồi "Kết nối". Kết quả mong đợi trong nhật ký:
   - `Phiên bản giao thức của vòng: 3` trên Band 10 đã thử
   - `HMAC của vòng khớp: khóa đúng`
   - Trạng thái chuyển sang **Đã xác thực với vòng**
6. Gửi lại nội dung nhật ký nếu có lỗi. Nhật ký **không** chứa khóa.

## Đã thử trên máy thật (20/12/2026, POCO X8 Pro Max HyperOS 4 / Android 17, Band 10 C6B9)

- **Bắt tay thành công**: Band 10 dùng **SPP** (`00001101`), version reply = **3**, khung V2 (`a5 a5`).
  Session config của vòng: `02 | 01:000300 | 02:0080 | 03:0300 | 04:803e`.
- HMAC khớp, lệnh 1/27 về, sau đó vòng tự gửi lệnh mã hóa AES-CTR và giải mã đúng:
  2/42, 18/0, 17/7 (năm 2026/2027), 10/3 (hỏi thời tiết, mã vị trí `accu:…`).
- **Trên máy Xiaomi, kết nối SPP do `com.xiaomi.mi_connect_service` (Xiaomi Interconnectivity, uid 1000) giữ**,
  không phải Mi Fitness. Buộc dừng Mi Fitness là chưa đủ: phải buộc dừng cả `mi_connect_service`, nếu không
  Bluetooth sẽ báo `RFCOMM_CreateConnection already opened`. Cả hai tự chạy lại sau vài giây,
  nên WocaNav phải kết nối ngay sau khi dừng chúng.
- HyperOS chặn `pm grant` và `input tap` qua adb cho tới khi bật "Gỡ lỗi USB (Cài đặt bảo mật)".
  Bản debug hỗ trợ `am start -n com.wocami.wocanav/.MainActivity --ez connect true`
  (hoặc `--ez disconnect true`) và ghi nhật ký vào logcat với tag `WocaNav`.

Lệnh thử nhanh qua Wi-Fi (adb ở `<IP-điện-thoại>:5555`):

```powershell
$adb='adb'; & $adb connect <IP-điện-thoại>:5555; & $adb -s <IP-điện-thoại>:5555 shell "am force-stop com.xiaomi.mi_connect_service; am force-stop com.xiaomi.wearable; sleep 2; am start -n com.wocami.wocanav/.MainActivity --ez connect true"
```

## App Vela trên vòng

Sau khi xác thực, dùng thẻ **3. App trên vòng**. Nút **Gửi thử** gửi chỉ đường mẫu tới
`com.wocami.wocanav`. Nếu chưa có SHA của app, WocaNav tự hỏi danh sách trước khi gửi hoặc xóa.
Mốc 100% cho biết điện thoại đã gửi hết dữ liệu. Xem kết quả cài từ vòng (20/2) và danh sách mới
để xác nhận. Các thao tác với app đã có kiểm thử bằng vòng giả, còn cần thử trên Band 10 thật.
Từ yêu cầu cài (20/1) đến kết quả (20/2) hoặc lỗi, ứng dụng tạm ngừng gửi ảnh và tin dẫn đường.
Nếu vòng không trả lời một yêu cầu trong 60 giây, ứng dụng báo lỗi và cho phép thử lại.

Bản debug nhận từng lệnh sau qua adb sau khi kết nối. Thay tên file và mã app cho phù hợp.
Ví dụ bên dưới chạy trong shell trên điện thoại (`adb shell`).

```sh
am start -n com.wocami.wocanav/.MainActivity --ez listApps true
am start -n com.wocami.wocanav/.MainActivity --es installRpk /sdcard/Android/data/com.wocami.wocanav/files/nav.rpk
am start -n com.wocami.wocanav/.MainActivity --es sendJson '{"t":"nav","arrow":"left"}' --es app com.wocami.wocanav
am start -n com.wocami.wocanav/.MainActivity --es deleteApp com.wocami.wocanav
logcat -s WocaNav
```

Chỉ dùng lệnh xóa khi muốn gỡ app khỏi vòng. Tin nhắn nhận từ vòng (20/9) được ghi vào nhật ký.
Các số trường protobuf và liên kết tới Gadgetbridge và AstroBox nằm trong `protocol/RpkProtocol.kt`.

Giao thức tham khảo từ Gadgetbridge (AGPL-3.0). Mã ở đây được viết lại, không chép nguyên văn.
