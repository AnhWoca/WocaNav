# WocaNav: danh sách tính năng (Android, dùng cá nhân, chuyên bản đồ)

Thiết bị mục tiêu: Xiaomi Smart Band 10 (212×520 px), POCO X8 Pro Max (HyperOS).
Bố cục và chức năng tham khảo G Navigation, nhưng hình ảnh và thiết kế là của riêng mình.

## Màn hình trên vòng (một màn dẫn đường duy nhất, các lớp chồng lên nhau)

| Vùng | Nội dung | Cách cập nhật |
|---|---|---|
| Trên cùng | Giờ | Đồng hồ của vòng |
| Góc trái trên | Biển giới hạn tốc độ (vòng đỏ) và tốc độ hiện tại (ô xanh, đổi đỏ khi vượt) | Tin nhắn nhỏ, khoảng 1 lần/giây |
| Giữa | Ảnh bản đồ, tuyến đường, mũi tên vị trí, nhãn "Camera 350 m" | Ảnh do điện thoại vẽ, 2–3 giây/lần hoặc khi đi đủ xa |
| Dưới | Mũi tên rẽ, khoảng cách, tên đường | Tin nhắn nhỏ, gửi ngay khi đổi |

Mũi tên, tốc độ và khoảng cách vẽ bằng giao diện có sẵn của Vela, không vẽ vào ảnh bản đồ,
nên cập nhật được ngay mà không phải chờ gửi lại ảnh.

## Tùy chỉnh (app điện thoại, có bản xem trước trên vòng ở bên trái)

1. **Bản đồ**
   - Chất lượng ảnh: Tiết kiệm / Cân bằng / Sắc nét. Ảnh càng nét càng nặng, gửi chậm hơn và tốn pin hơn.
   - Mức zoom: Rộng / Chuẩn / Gần.
   - Màu đường đi (5 màu), màu mũi tên ở khúc cua.
   - Biểu tượng vị trí: mũi tên, chấm, xe máy, ô tô.
   - Hướng bản đồ: hướng đi luôn ở phía trên, hoặc hướng Bắc luôn ở phía trên.
2. **Cỡ & vị trí**: cỡ mũi tên, cỡ chữ tên đường, vị trí khối thông tin (trên hoặc dưới).
3. **Thông tin**: ô góc trên hiện gì: giờ, ETA, quãng đường còn lại, hoặc pin điện thoại.
4. **Tốc độ**: bật/tắt biển giới hạn, tốc độ hiện tại, cảnh báo camera.
   Ngưỡng báo quá tốc độ (ví dụ +5 km/h), khoảng cách báo camera trước (300/500/800 m).
5. **Độ sáng**: theo vòng, hoặc tăng tối đa khi đang dẫn đường.
6. **Rung**:
   - Rẽ: 200 m rung 1 lần, 100 m rung 2 lần, 50 m rung 3 lần; chỉnh được.
   - Camera: kiểu rung riêng.
   - Quá tốc độ: rung lặp lại.
7. **Tay đeo**: tay trái hoặc phải, và màu dây cho bản xem trước.

## Nguồn dẫn đường

- **Google Maps**: đọc thông báo dẫn đường. Cần quyền "Truy cập thông báo".
- **Bản đồ riêng**: tìm địa điểm, chọn xe máy hoặc ô tô, 2–3 tuyến gợi ý.
- Cả hai chế độ đều dùng GPS của điện thoại để tính tốc độ, tra giới hạn tốc độ và camera.

## Giới hạn tốc độ: lấy dữ liệu ở đâu

1. **OpenStreetMap, thẻ `maxspeed`** (miễn phí, chạy offline).
   - Tải bản Việt Nam từ Geofabrik, tiền xử lý thành SQLite gồm các đoạn đường và giới hạn của từng đoạn.
   - Trên điện thoại, khớp vị trí GPS vào đoạn đường gần nhất có cùng hướng.
   - Độ phủ ở Việt Nam chưa đủ: đường lớn và cao tốc thường có, đường nhỏ hay thiếu.
2. **Giới hạn mặc định theo luật** khi OSM không có dữ liệu.
   Dựa vào loại đường, có dải phân cách hay không, trong hay ngoài khu dân cư, và loại xe
   (Thông tư 38/2024/TT-BGTVT). Hiển thị dưới dạng "ước tính" bằng màu khác.
3. **Mapbox Directions** (`annotations=maxspeed`): khi dùng chế độ bản đồ riêng, lấy kèm giới hạn
   cho từng đoạn trên tuyến. Gói miễn phí dư cho dùng cá nhân. Dữ liệu cũng có nguồn gốc OSM.
4. Có trả phí: HERE (giới hạn tốc độ và camera tốc độ), TomTom. Không cần cho bản dùng cá nhân.

## Camera phạt nguội: lấy dữ liệu ở đâu

Không có API công khai, miễn phí nào có danh sách camera phạt nguội đầy đủ ở Việt Nam.
Danh sách của Vietmap Live hay G Navigation là dữ liệu riêng của họ.

1. **OSM**: các điểm `highway=speed_camera` và quan hệ `enforcement`. Ở Việt Nam có ít.
2. **Tự thu thập** (chính xác nhất khi dùng cá nhân):
   - Nút "Đánh dấu camera ở đây" trên app.
   - Nhập file CSV/GPX từ cộng đồng (nhóm Facebook, file chia sẻ).
   - Lưu SQLite trên máy, tra theo vị trí và hướng di chuyển.
3. **SCDB.info**: cơ sở dữ liệu camera tốc độ toàn cầu, có phí. Độ phủ ở Việt Nam cần kiểm tra trước khi mua.
4. **NavBridge** (`DangLamTung/navbridge`, file `assets/offline_map/vietnam_cameras.json`, khoảng 6,2 MB,
   khoảng 8.618 điểm):
   - Mỗi bản ghi có các trường `name, lat, lng, focus (speed|violations), type, source, heading`.
   - Nguồn dữ liệu trộn lẫn: OSM (ODbL), Vietmap và Waze (dữ liệu thương mại, điều khoản của họ không cho phép lấy ra dùng lại),
     cùng danh sách phạt nguội do công an các tỉnh công bố.
   - Mã nguồn theo MIT, nhưng chính README của dự án nói giấy phép MIT không áp dụng cho dữ liệu.
   - Cách dùng: chỉ dùng trên máy cá nhân, không đóng gói vào bản phát hành.
     Khi nhập, lọc theo trường `source` để có thể bỏ các bản ghi `vietmap`/`waze`.
     Bản ghi có `heading` thì chỉ cảnh báo khi đi đúng chiều.

Cách làm: dữ liệu camera và giới hạn tốc độ lấy định kỳ (ví dụ hằng tuần), lưu vào SQLite trên máy,
tra cứu offline. Không gọi Overpass trực tiếp khi đang chạy xe: máy chủ công cộng giới hạn số lượt gọi
và có thể mất mạng.

## Kỹ thuật

- **Android**: Kotlin, Jetpack Compose, MapLibre Native (bản đồ, chụp ảnh khung cho vòng),
  nền OpenFreeMap (miễn phí, không cần key), tìm đường Valhalla (FOSSGIS) hoặc Mapbox, tìm địa điểm Photon.
  Foreground service chạy suốt khi dẫn đường. `NotificationListenerService` đọc Google Maps.
- **Kết nối vòng**: tự hiện thực giao thức đã tóm tắt trong `docs/giao-thuc-xiaomi-gadgetbridge.md`
  (bắt tay bằng khóa, cài `.rpk`, gửi tin, chống kẹt tin khi app đã mở sẵn).
- **App trên vòng**: Vela JS (QuickApp), một trang dẫn đường, nhận JSON nhỏ và ảnh bản đồ.

## Lộ trình

1. Bắt tay được với Band 10 và cài được một `.rpk` "hello".
2. Màn chữ: mũi tên, khoảng cách, tên đường từ Google Maps, kèm rung.
3. Tốc độ hiện tại và giới hạn tốc độ từ OSM offline.
4. Ảnh bản đồ và các tùy chỉnh.
5. Camera: tự đánh dấu, nhập file.
6. Bản đồ riêng (tìm đường không cần Google Maps).
