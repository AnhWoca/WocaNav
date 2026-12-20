# Chỉ đường · WocaNav 0.5.1

Ứng dụng Xiaomi Vela JS cho Xiaomi Smart Band 10. Điện thoại Android tính lộ trình và gửi từng chỉ dẫn đến trang duy nhất `pages/nav`. Khi mở ứng dụng mà chưa nhận được chỉ dẫn, vòng tay hiện “Mở WocaNav trên điện thoại để bắt đầu”.

**Điều kiện để kết nối Android.** Theo [tài liệu Interconnect của Xiaomi](https://iot.mi.com/vela/quickapp/en/features/network/interconnect.html), hai ứng dụng phải có cùng tên gói `com.wocami.wocanav` và cùng chữ ký. Bản RPK hiện dùng khóa thử nghiệm tạo tại máy này. Nếu Android đã có khóa riêng, hãy dùng chứng thư và khóa ký của bản Android tương ứng để đóng gói lại RPK trước khi thử kết nối.

## Dựng ứng dụng trên Windows

Đã thử với Node.js 26.13.0 và npm 11.20.0. CLI yêu cầu Node.js từ 18. Mở PowerShell trong thư mục dự án. Các lệnh dưới đây giữ bộ nhớ đệm npm và tệp tạm trong dự án.

```powershell
New-Item -ItemType Directory -Force .tmp | Out-Null
$env:TEMP = "$PWD\.tmp"
$env:TMP = $env:TEMP
$env:npm_config_cache = "$PWD\.npm-cache"
npm.cmd ci
```

Nếu đã có `node_modules` và cặp PEM trong `sign/` như thư mục bàn giao, có thể chạy ngay hai lệnh sau. Nếu lấy mã nguồn từ Git và thiếu khóa, xem mục **Khóa ký** trước.

```powershell
npm.cmd run release
npm.cmd test
```

- Bản release được ghi vào `dist/com.wocami.wocanav.release.0.5.1.rpk`.
- `npm.cmd run build` tạo bản debug tại `dist/com.wocami.wocanav.debug.0.5.1.rpk`.
- `npm.cmd run icons` tạo lại tám chỉ hướng, biểu tượng ứng dụng, biểu tượng camera, vòng nét đứt và ba biểu tượng vị trí từ các đường vector trong `scripts/icons.cjs`. PNG đã có sẵn trong `src/common/`. Sau khi sửa ảnh hoặc mã, hãy dựng lại release rồi chạy kiểm thử.

Dự án cài [aiot-toolkit](https://iot.mi.com/vela/quickapp/en/tools/toolkit/start.html) cục bộ bằng `npm.cmd i -D --save-exact aiot-toolkit@2.0.5`. Phiên bản phụ thuộc được cố định trong `package-lock.json`. Không cần cài CLI toàn hệ thống.

`scripts/aiot.cjs` gọi chính CLI `aiot release` hoặc `aiot build` trong thư mục tạm dưới `.tmp/`. Toolkit 2.0.5 tạo thư mục ngang cấp với dự án và ghi cấu hình vào thư mục người dùng, nên script đặt cả hai trong vùng tạm này. Script kiểm tra RPK mới tạo có chứa chứng thư mong đợi rồi chép nguyên tệp vào `dist/`.

## Khóa ký

CLI 2.0.5 không có lệnh tạo khóa riêng. Đã dùng [quy trình OpenSSL do Xiaomi hướng dẫn cho AIoT-IDE](https://iot.mi.com/vela/quickapp/en/guide/start/use-ide.html) và thêm `-subj` để không phải nhập thông tin thủ công. Bộ ký của toolkit dùng chung `sign/private.pem` và `sign/certificate.pem` cho debug và release.

Chỉ chạy lệnh sau khi cần tạo **khóa thử nghiệm mới** và máy đã cài OpenSSL. Giữ lại khóa cũ nếu muốn cập nhật ứng dụng đã cài.

```powershell
if ((Test-Path sign/private.pem) -or (Test-Path sign/certificate.pem)) {
    throw "Đã có tệp ký. Dừng để tránh ghi đè."
}
New-Item -ItemType Directory -Force sign | Out-Null
openssl req -newkey rsa:2048 -nodes -keyout sign/private.pem -x509 -days 3650 -out sign/certificate.pem -subj "/CN=WocaNav Local/O=WocaMi/C=VN"
```

Khóa riêng không có mật khẩu. Hãy sao lưu an toàn, không đưa lên Git hoặc gửi kèm RPK. Thư mục `sign/` đã nằm trong `.gitignore`. Khi dùng khóa Android, làm theo phần *Development Considerations* của [Interconnect](https://iot.mi.com/vela/quickapp/en/features/network/interconnect.html) để xuất cặp PEM từ keystore. Đặt cặp phù hợp trong `sign/release/` hoặc `sign/debug/`. Toolkit ưu tiên cặp trong thư mục tương ứng trước cặp ở `sign/`.

## Màn hình và giao thức

- [Bảng kích thước của Xiaomi](https://iot.mi.com/vela/quickapp/en/guide/multi-screens/) ghi Band 10 có màn hình hình viên nang 212×520 px. Giao diện dọc dùng `config.designWidth = 212`. [Đặc tả manifest](https://iot.mi.com/vela/quickapp/en/guide/framework/manifest.html) chỉ hỗ trợ `watch` trong `deviceTypeList`, nên dự án dùng `["watch"]`. Trong trình giả lập, chọn cấu hình `xiaomi10Band`.
- `interconnect.instance()` tự quản lý kết nối. Khi đã kết nối lúc mở trang hoặc khi nhận `onopen`, ứng dụng gọi `send` với đối tượng `data` là `{"t":"hello","v":"0.5.1"}` theo kiểu dữ liệu Xiaomi quy định. Mỗi lần kết nối lại sẽ gửi lời chào mới.
- Android gửi một chuỗi JSON UTF-8 cho mỗi lần cập nhật. Trang đọc `event.data` và cũng nhận chuỗi trực tiếp. Mỗi ví dụ dưới đây là một tin riêng biệt.

```json
{"t":"nav","arrow":"left","dist":"120","unit":"m","street":"Lê Thánh Tôn","eta":"14:52","remain":"3,2 km","speed":34,"limit":50,"est":false,"over":false,"cam":{"d":350,"limit":50},"vibrate":0,"theme":"light","puck":"bike"}
```

```json
{"t":"drive","speed":34,"limit":50,"est":true,"over":false,"cam":null,"theme":"dark","puck":"dot"}
```

```json
{"t":"idle"}
```

Mỗi tin `nav` hoặc `drive` thay toàn bộ thông tin phủ trên bản đồ. `theme` nhận `light` (mặc định) hoặc `dark`. Đồng hồ dùng giờ trên vòng tay. Chế độ `drive` giữ ô tốc độ lớn, chuyển nhãn camera xuống dưới biểu tượng vị trí và ẩn bảng chỉ dẫn. Trong `nav`, tên đường nằm trên một dòng, sau đó là quãng đường còn lại và giờ đến, ví dụ `3,2 km · 14:52`. Nếu thiếu một trường, chỉ hiện trường còn lại. Trong `nav`, các giá trị `arrow` gồm `straight`, `left`, `right`, `slight-left`, `slight-right`, `u-turn`, `roundabout` và `arrive`. Nếu hướng không xác định, ứng dụng để trống vùng mũi tên để tránh chỉ sai. JSON lỗi, loại tin lạ và trường bổ sung được bỏ qua.

Cả `nav` và `drive` đều nhận trường tùy chọn `puck`. Giá trị `arrow` giữ mũi tên xanh trong vòng tròn trắng, `dot` hiển thị chấm xanh có viền trắng và quầng sáng, còn `bike` hiển thị xe máy màu trắng trong vòng tròn xanh. Khi thiếu trường này hoặc giá trị không hợp lệ, vòng tay dùng `arrow`. Trường `arrow` trong tin `nav` vẫn chọn hướng rẽ độc lập với `puck`.

Bảng chỉ dẫn dùng nền tối `rgba(20, 24, 32, 0.60)` và chữ trắng trong cả hai giao diện. Độ trong suốt chỉ áp dụng cho [màu nền](https://iot.mi.com/vela/quickapp/en/components/general/color.html). [Các góc bo](https://iot.mi.com/vela/quickapp/en/components/general/style.html) có bán kính 24 px.

`limit` và `speed` là số theo km/h. Mỗi huy hiệu tự ẩn khi thiếu dữ liệu hoặc nhận `null`. Tốc độ 0 vẫn hiển thị. Khi `est` là `true`, biển giới hạn có viền xám nét đứt và dấu ~. Khi `over` là `true`, nền tốc độ chuyển từ xanh sang đỏ và nhấp nháy nếu thiết bị hỗ trợ hiệu ứng.

Trong cả hai chế độ, `cam.d` là khoảng cách đến camera tính bằng mét. Từ 1.000 m, ứng dụng hiển thị km với một chữ số thập phân, ví dụ 1,2 km. Nhãn tối `Camera 350 m` chuyển đỏ khi còn dưới 150 m. Vẫn nhận `cam.limit` nhưng chỉ hiển thị biển giới hạn từ trường `limit` như trong mẫu bản đồ. Gửi `cam: null` hoặc bỏ trường này để ẩn cảnh báo.

Ứng dụng yêu cầu [giữ sáng màn hình](https://iot.mi.com/vela/quickapp/en/features/system/brightness.html) khi trang đang hiển thị ở chế độ `nav` hoặc `drive`. Khi ẩn hoặc đóng trang, nhận `idle` hay mất kết nối, ứng dụng nhả yêu cầu giữ sáng và hủy các nhịp rung đang chờ. Cả ba loại tin đều có thể yêu cầu `vibrate` bằng 0, 1 hoặc 2 [nhịp rung ngắn](https://iot.mi.com/vela/quickapp/en/features/system/vibrator.html), cách nhau 350 ms. Điện thoại cần gửi `idle` khi kết thúc hành trình, kể cả sau chỉ dẫn `arrive`.

## Bản đồ từ điện thoại

Điện thoại vẽ sẵn tuyến đường trên JPEG 212×520, đặt vị trí hiện tại tại **(106, 328)** tính từ góc trên trái. Vòng tay tự vẽ biểu tượng `puck` tại điểm này. Mã hóa cả ảnh thành một chuỗi base64 chuẩn rồi chia thành các phần tối đa khoảng 6 KB. Gửi mỗi phần trong một tin riêng, ví dụ sau minh họa cấu trúc tin.

```json
{"t":"img","id":17,"i":0,"n":5,"d":"<base64 chunk>"}
```

- Tăng `id` sau mỗi ảnh. Với cùng `id`, giữ nguyên số phần `n` và đánh số `i` từ 0 đến `n - 1`. Các phần có thể đến sai thứ tự. Ứng dụng bỏ phần trùng, ảnh cũ và ảnh còn thiếu khi gặp mã mới. Để giới hạn bộ nhớ, mỗi ảnh tối đa 512 KiB base64 và 1.024 phần.
- Vòng tay giải mã trực tiếp vào `Uint8Array`, ghi bất đồng bộ bằng [file.writeArrayBuffer](https://iot.mi.com/vela/quickapp/en/features/data/file.html) và chỉ đổi [ảnh nền](https://iot.mi.com/vela/quickapp/en/components/basic/image.html) sau khi ghi thành công. Mỗi lần ghi dùng một [URI nội bộ](https://iot.mi.com/vela/quickapp/en/guide/framework/project-structure.html) riêng dạng `internal://files/map_<phiên>_<số>.jpg`, kể cả khi điện thoại bắt đầu lại từ `id` cũ. Ảnh đến trong lúc ghi bị bỏ qua. Nhật ký ghi mã ảnh, kích thước và thời gian nhận, giải mã, ghi tệp theo ms.
- Khi mở trang, vòng tay quét `internal://files/` để xóa các tệp `map*.jpg` còn sót, kể cả `map0.jpg` và `map1.jpg`. Sau khi đổi nguồn ảnh, ứng dụng gọi `file.delete` bất đồng bộ để xóa tệp trước đó. Nếu dọn tệp thất bại, ứng dụng quét lại khi đổi hoặc gỡ ảnh. Tệp đang hiển thị và tệp đang ghi luôn được giữ lại.
- Khi chưa có ảnh hoặc sau 10 giây kể từ khi nhận đủ ảnh gần nhất đã ghi thành công, vòng tay dùng nền sáng `#e9edf2` hoặc tối `#1c2230`. Tin `nav` và `drive` vẫn cập nhật độc lập. Khi nhận `idle` hoặc mất kết nối, vòng tay bỏ ảnh đang hiển thị và cho phép bắt đầu lại số thứ tự ảnh.

Sau khi ghi tệp thành công và đổi `mapUri` gắn với `src` của ảnh, vòng tay gửi một tin qua Interconnect. Ví dụ với ảnh số 17 đã nhận đủ các phần và ghi thành công.

```json
{"t":"ack","id":17,"ms":58,"rx":31,"wr":23}
```

Vòng tay dùng `Date.now()` để tính thời gian theo mili giây. `rx` tính từ phần đầu tiên nhận được đến khi nhận đủ các phần. `wr` tính từ khi bắt đầu ghi tệp đến khi nhận thông báo ghi thành công. `ms` tính từ phần đầu tiên đến khi đổi nguồn ảnh, bao gồm cả thời gian giải mã. Nếu trang đang ẩn hoặc chưa có chỉ dẫn, vòng tay đợi đến khi trang hiện ở chế độ `nav` hoặc `drive` mới gửi tin cho ảnh mới nhất còn hiệu lực. Thời gian chờ này không cộng vào `ms`. Ảnh bị bỏ qua không có tin xác nhận. Vòng tay không chờ phản hồi và không gửi lại khi gặp lỗi.

## Kiểm tra

`npm.cmd test` đọc **bản release trong dist**. Các bài kiểm thử kiểm tra CRC, manifest, chứng thư, ảnh, sau đó chạy JavaScript đã biên dịch với Interconnect, tệp, màn hình, rung và bộ đếm giờ giả lập. Kiểm thử này không xác nhận firmware sẽ chấp nhận gói.

Bản 0.4.0 đã được kiểm tra trên Band 10 thật. Bản 0.5.1 tăng `versionCode` lên 6 và dùng lại tên gói cùng khóa ký. Để kiểm tra bản mới trên thiết bị, cài đè lên bản cũ, mở trang và kiểm tra Android nhận `hello`. Thử ba giá trị `puck` trong cả hai chế độ và kiểm tra bản đồ có hiện dưới bảng chỉ dẫn ở cả nền sáng lẫn nền tối. Thử cả hai giao diện với tên đường dài, `cam.d` bằng 150 rồi 149, `over: true` và `vibrate: 2`. Gửi vài ảnh bản đồ tối rồi chuyển sang sáng và gửi ít nhất ba ảnh sáng liên tiếp. Kiểm tra bản đồ vẫn sáng sau ảnh đầu tiên. Thử chiều ngược lại trong cả `nav` và `drive`, kiểm tra đồng hồ và nhãn camera ở xa đổi màu ngay khi nhận `theme`, kể cả khi ảnh mới chưa đến. Kiểm tra Android nhận đúng một tin `ack` cho mỗi ảnh hiển thị, đúng `id` và đủ ba trường thời gian. Ngừng gửi ảnh 10 giây, kiểm tra nền trơn và chỉ dẫn, sau đó gửi tiếp ảnh và kiểm tra việc nhả giữ sáng khi về `idle`.
