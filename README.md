<p align="center">
  <img src="assets/icon.png" width="108" alt="Biểu tượng WocaNav">
</p>
<h1 align="center">WocaNav</h1>
<p align="center"><strong>Dẫn đường xe máy trên cổ tay với Xiaomi Smart Band 10.</strong></p>
<p align="center">
  <a href="LICENSE"><img alt="Giấy phép MIT" src="https://img.shields.io/badge/Gi%E1%BA%A5y_ph%C3%A9p-MIT-38586b"></a>
  <img alt="Android 12 trở lên" src="https://img.shields.io/badge/Android-12%2B-327657?logo=android&amp;logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-7054ad?logo=kotlin&amp;logoColor=white">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack_Compose-1569ac?logo=jetpackcompose&amp;logoColor=white">
</p>

<p align="center">
  <a href="#anh-gioi-thieu"><img src="assets/dien-thoai-va-vong.png" width="480" alt="Cùng một chỉ dẫn rẽ trái sau 120 m trên điện thoại và vòng tay"></a>
</p>
<p align="center"><a href="https://github.com/AnhWoca/WocaNav/releases/latest"><strong>Tải APK</strong></a> · <a href="#cai-dat"><strong>Cài đặt trong 6 bước</strong></a> · <a href="#su-dung">Cách sử dụng</a> · <a href="#hoi-dap">Xử lý sự cố</a></p>

**Còn 120 m nữa, rẽ trái vào đường Lê Thánh Tôn.** Trên vòng tay, bạn thấy ngay hướng rẽ, tốc độ và giờ đến dự kiến. Điện thoại có thể nằm trong túi suốt chuyến đi.

WocaNav là dự án Android mã nguồn mở dành cho người đi xe máy. Sau lần ghép đôi đầu tiên với Mi Fitness, điện thoại kết nối trực tiếp với vòng qua Bluetooth. Bạn có thể tìm đường trong Woca Maps hoặc tiếp tục dùng Google Maps.

## Mục lục

| Bắt đầu | Tìm hiểu dự án |
| --- | --- |
| [Tính năng nổi bật](#tinh-nang) · [Yêu cầu](#yeu-cau) | [Kiến trúc](#kien-truc) · [Build từ mã nguồn](#bien-dich) |
| [Cài đặt từng bước](#cai-dat) · [Hướng dẫn sử dụng](#su-dung) | [Nguồn dữ liệu và ghi công](#ghi-cong) · [Quyền riêng tư](#rieng-tu) |
| [Câu hỏi thường gặp và xử lý sự cố](#hoi-dap) | [Miễn trừ trách nhiệm](#an-toan) · [Giấy phép](#giay-phep) |

<a name="tinh-nang"></a>
## Tính năng nổi bật

### Một tuyến đường, hai màn hình

- **Woca Maps** tìm địa điểm tại Việt Nam và tính tuyến xe máy bằng Valhalla. Ứng dụng đọc chỉ dẫn tiếng Việt, tìm tuyến mới khi đi lệch đường và báo khi đến nơi.
- **Google Maps** cho phép bạn chia sẻ điểm đến hoặc tuyến sang WocaNav. Bạn cũng có thể để Google Maps dẫn đường và chuyển chỉ dẫn từ thông báo lên vòng.
- **Chỉ đường** trên vòng hiển thị bản đồ cập nhật theo GPS, mũi tên, khoảng cách đến chỗ rẽ, tên đường, quãng đường còn lại và giờ đến dự kiến. Khi có dữ liệu, bạn còn thấy tốc độ và giới hạn tốc độ.

<table>
<tr><th width="33%">Theo hướng đi</th><th width="33%">Khi lỡ rẽ</th><th width="33%">Khi đến nơi</th></tr>
<tr>
<td align="center"><img width="190" src="assets/ban-ngay.png" alt="Tuyến màu xanh và hướng rẽ tiếp theo"></td>
<td align="center"><img width="190" src="assets/doi-tuyen.png" alt="Woca Maps đang tìm đường mới"></td>
<td align="center"><img width="190" src="assets/den-noi.png" alt="Báo đến nơi và giờ đến thực tế"></td>
</tr>
</table>

### Lời nhắc cho người đi xe máy

- WocaNav đối chiếu tốc độ GPS với dữ liệu OpenStreetMap và áp trần theo loại xe, loại đường và khu vực. Ứng dụng đánh dấu những giới hạn phải ước tính.
- Bạn có thể chọn ngưỡng báo vượt tốc độ, khoảng cách báo camera và nhắc trước đèn giao thông, đường sắt giao cắt hay gờ giảm tốc.
- Điện thoại đọc cảnh báo bằng tiếng Việt. Vòng có thể rung theo từng mốc trước khi rẽ.

### Tùy chỉnh theo cách bạn đeo vòng

- Chọn bản đồ sáng, tối hoặc tự đổi theo giờ. Đổi màu tuyến, kích thước chỉ dẫn, mức thu phóng và hướng đeo.
- Đồng hồ chữ xanh trên vòng được đồng bộ khi kết nối và khi điện thoại đổi giờ hoặc múi giờ.
- Nhận tin Zalo, SMS và cuộc gọi di động. Khi đang dẫn đường, mặc định vòng chỉ báo cuộc gọi.
- Trên điện thoại, màn hình chào, các nút nổi và thanh điều hướng cong giúp bạn nhận ra từng khu vực thao tác.

<table>
<tr><th width="33%">Lời nhắc tiếng Việt</th><th width="33%">Nhịp rung trước chỗ rẽ</th><th width="33%">Xem trước trên vòng</th></tr>
<tr>
<td align="center"><img width="190" src="assets/giong-noi.png" alt="Chọn cảnh báo đọc thành tiếng"></td>
<td align="center"><img width="190" src="assets/rung.png" alt="Chọn số lần rung ở từng khoảng cách"></td>
<td align="center"><img width="190" src="assets/giao-dien.png" alt="Tùy chỉnh giao diện với hình xem trước vòng tay"></td>
</tr>
</table>

<a name="anh-gioi-thieu"></a>
## Ảnh giới thiệu các màn hình

Ảnh chụp từ ứng dụng thật với dữ liệu mẫu.

<table>
<tr><td align="center" width="50%"><img src="assets/gif/01-tong-quan.gif" width="260" alt="Màn chào, trang chủ, kết nối và cài đặt"><br><sub>Màn chào, trang chủ, kết nối và cài đặt</sub></td><td align="center" width="50%"><img src="assets/gif/02-huong-dan-ket-noi.gif" width="260" alt="Hướng dẫn lấy khóa vòng từng bước"><br><sub>Hướng dẫn lấy khóa vòng từng bước</sub></td></tr>
<tr><td align="center" width="50%"><img src="assets/gif/03-woca-maps.gif" width="260" alt="Chia sẻ địa điểm → Woca Maps tính tuyến xe máy → đến nơi"><br><sub>Chia sẻ địa điểm → Woca Maps tính tuyến xe máy → đến nơi</sub></td><td align="center" width="50%"><img src="assets/gif/04-dan-duong-dem.gif" width="260" alt="Bản đồ ngày, đêm và màn dẫn đường"><br><sub>Bản đồ ngày, đêm và màn dẫn đường</sub></td></tr>
<tr><td align="center" width="50%"><img src="assets/gif/05-canh-bao-duong.gif" width="260" alt="Cảnh báo đèn giao thông, đường sắt, gờ giảm tốc"><br><sub>Cảnh báo đèn giao thông, đường sắt, gờ giảm tốc</sub></td><td align="center" width="50%"><img src="assets/gif/06-toc-do-camera.gif" width="260" alt="Tốc độ, giới hạn và camera phạt nguội"><br><sub>Tốc độ, giới hạn và camera phạt nguội</sub></td></tr>
<tr><td align="center" width="50%"><img src="assets/gif/07-tuy-chinh-vong.gif" width="260" alt="Tùy chỉnh màn hình vòng và kiểu rung"><br><sub>Tùy chỉnh màn hình vòng và kiểu rung</sub></td><td align="center" width="50%"><img src="assets/gif/08-xe-va-giong-noi.gif" width="260" alt="Loại xe và giọng nói tiếng Việt"><br><sub>Loại xe và giọng nói tiếng Việt</sub></td></tr>
<tr><td align="center" width="50%"><img src="assets/gif/09-thong-bao.gif" width="260" alt="Thông báo Zalo, tin nhắn, cuộc gọi lên vòng"><br><sub>Thông báo Zalo, tin nhắn, cuộc gọi lên vòng</sub></td><td align="center" width="50%"><img src="assets/gif/10-pin-vong.gif" width="260" alt="Pin của vòng trên điện thoại"><br><sub>Pin của vòng trên điện thoại</sub></td></tr>
</table>

<a name="yeu-cau"></a>
## Yêu cầu

- Điện thoại **Android 12 trở lên** (API 31), có Bluetooth và GPS. Cần mạng để tìm địa điểm, tính lại tuyến và tải dữ liệu chưa lưu.
- **Xiaomi Smart Band 10** đã ghép đôi với Mi Fitness ít nhất một lần để lấy khóa xác thực của chính vòng đó. Không cần để Mi Fitness chạy sau khi đã nhập khóa.
- Google Maps chỉ cần cho chế độ dùng chỉ dẫn của Google. Để nghe lời nhắc, hãy cài giọng tiếng Việt trong phần chuyển văn bản thành giọng nói của Android.

<a name="cai-dat"></a>
## Cài đặt từng bước

Thực hiện khi đã dừng xe. Các bước dưới đây bắt đầu từ lúc cài APK. Trong mục **Hướng dẫn** của ứng dụng, bạn có thể chạm số bước để chuyển thẳng đến phần cần làm.

### 1. Cài APK trên điện thoại

Tải tệp `WocaNav-0.6.0.apk` từ [mục Releases](https://github.com/AnhWoca/WocaNav/releases/latest). Mở tệp và chọn **Cài đặt**. Nếu Android hỏi, chỉ cho phép cài từ ứng dụng đang mở tệp khi bạn tin cậy nguồn tải. Mở WocaNav để vào **Hướng dẫn**.

### 2. Cấp quyền cần dùng

Chạm bước **4 · Quyền và cài đặt điện thoại** trong ứng dụng. Chọn **Cấp tất cả quyền còn thiếu** hoặc mở riêng từng mục.

| Quyền | Khi nào cần |
| --- | --- |
| Thiết bị ở gần | Kết nối Bluetooth với vòng. |
| Vị trí chính xác | Theo dõi hành trình, tính tốc độ và xác định cảnh báo gần bạn. |
| Thông báo | Hiện trạng thái dẫn đường và nút dừng trên điện thoại. |
| Truy cập thông báo | Đọc chỉ dẫn của Google Maps và chuyển thông báo đã chọn lên vòng. |
| Điện thoại, nhật ký cuộc gọi và danh bạ | Tùy chọn nếu bạn cần báo cuộc gọi, nhận diện người gọi hoặc điều khiển cuộc gọi từ vòng. |

**Trên HyperOS hoặc MIUI**, mở thông tin ứng dụng WocaNav, bật **Tự khởi động** và đặt **Tiết kiệm pin → Không giới hạn**. Quay lại WocaNav và đánh dấu **Đã bật?** cho hai mục này. Ứng dụng không tự kiểm tra được thiết lập của hệ thống.

Nếu quyền đọc thông báo bị chặn và bạn tin cậy APK, vào **Thông tin ứng dụng → WocaNav → ⋮ → Cho phép cài đặt bị hạn chế**, rồi bật lại **Truy cập thông báo**.

### 3. Lấy khóa bằng hướng dẫn động

Trong WocaNav, mở **Kết nối → Khóa xác thực → Xem hướng dẫn**. Bảng hướng dẫn minh họa lần lượt năm thao tác sau.

1. Mở Mi Fitness và chọn **Hồ sơ**.
2. Chọn **Giới thiệu ứng dụng này**.
3. Chạm nhanh vào logo Mi Fitness khoảng sáu lần.
4. Nhấn **OK** để lưu nhật ký trên điện thoại.
5. Trở lại WocaNav, chọn **Đã lưu nhật ký** hoặc **Chọn tệp nhật ký** tùy bước đang mở, rồi chọn tệp ZIP mới nhất. WocaNav tự đọc và lưu khóa.

Tên mục có thể thay đổi theo phiên bản Mi Fitness. Hãy giữ riêng tệp ZIP, không gửi cho người khác hoặc đính kèm khi báo lỗi.

<table>
<tr><th width="33%">1 · Mở WocaNav</th><th width="33%">2 · Kiểm tra quyền</th><th width="33%">3 · Làm theo hình động</th></tr>
<tr>
<td align="center"><img width="180" src="assets/chao-mung.png" alt="Màn hình chào khi mở WocaNav"></td>
<td align="center"><img width="180" src="assets/cap-quyen.png" alt="Các quyền cần kiểm tra trên điện thoại"></td>
<td align="center"><img width="180" src="assets/lay-khoa.png" alt="Minh họa thao tác chạm logo trong Mi Fitness"></td>
</tr>
</table>

### 4. Kết nối vòng tay

Buộc dừng Mi Fitness. Kiểm tra vòng vẫn xuất hiện trong danh sách thiết bị đã ghép đôi ở **Cài đặt Bluetooth** của Android. Trong WocaNav, mở **Chọn và kết nối vòng → Làm mới**, chọn đúng Xiaomi Smart Band 10 rồi nhấn **Kết nối**. Chờ trạng thái **Đã kết nối và xác thực**.

<p align="center"><img width="420" src="assets/ket-noi.png" alt="Thẻ Xiaomi Smart Band 10 có trạng thái Đã kết nối"></p>

### 5. Cài ứng dụng Chỉ đường lên vòng

Trong **Hướng dẫn**, chọn bước **3 · Cài app “Chỉ đường” lên vòng** và nhấn **Cài / cập nhật**. Đặt hai thiết bị gần nhau. Mốc 100% cho biết điện thoại đã gửi xong gói cài. Hãy chờ vòng xác nhận, rồi vào **Kết nối → Khởi chạy**.

### 6. Bắt đầu hành trình đầu tiên

Bật GPS và mạng. Tại **Trang chủ → Nguồn dẫn đường**, chọn **Woca Maps**. Nhập một địa điểm gần bạn, kiểm tra tên và tuyến đề xuất rồi nhấn **Dẫn đường bằng Woca Maps**. Trước khi khởi hành, kiểm tra hướng rẽ trên vòng. Khi nhận diện đã đến nơi, Woca Maps tự dừng sau khoảng 10 giây. Nếu muốn kết thúc sớm, hãy đỗ xe an toàn rồi chọn **Kết thúc**.

<table>
<tr><th width="50%">5 · Mở Chỉ đường trên vòng</th><th width="50%">6 · Xác nhận tuyến xe máy</th></tr>
<tr><td align="center"><img width="190" src="assets/cai-tren-vong.png" alt="Nút Khởi chạy sau khi cài Chỉ đường"></td>
<td align="center"><img width="190" src="assets/chon-tuyen.png" alt="Bản đồ xem trước tuyến và thời gian dự kiến"></td></tr>
</table>

<a name="su-dung"></a>
## Hướng dẫn sử dụng

### Tìm đường bằng Woca Maps

Chọn **Woca Maps**, nhập tên hoặc địa chỉ vào ô **Bạn muốn đi đâu?** rồi nhấn tìm kiếm. Nếu có nhiều địa điểm trùng tên, chọn **Đổi** để xem địa chỉ khác. Bạn cũng có thể chọn **Trạm xăng** để tìm điểm đổ xăng gần vị trí hiện tại.

Chạm tuyến muốn đi trên bản đồ nếu có nhiều lựa chọn. Woca Maps dùng cấu hình `motor_scooter` của Valhalla, ưu tiên tránh đường cao tốc và đường thu phí. Kiểm tra biển cấm và hướng lưu thông trước khi đi. Nếu lỡ rẽ, tiếp tục đi an toàn để ứng dụng tính lại tuyến.

### Chia sẻ địa điểm hoặc tuyến từ Google Maps

Trong Google Maps, mở địa điểm hoặc tuyến và chọn **Chia sẻ → WocaNav**. Chờ liên kết được đọc, kiểm tra điểm đến rồi chọn cách dẫn đường.

- **Dẫn đường bằng Woca Maps** tính lại tuyến xe máy từ những điểm mà ứng dụng đọc được. Đường đi có thể khác tuyến gốc. Kiểm tra số điểm dừng trên bảng xác nhận.
- **Mở bằng Google Maps** dẫn từ vị trí hiện tại đến điểm cuối. Các điểm dừng trung gian có thể bị bỏ qua khi mở lại. Kiểm tra chế độ **Xe máy** trong Google Maps.

<p align="center"><img width="355" src="assets/chia-se.png" alt="Bảng xác nhận điểm đến và cảnh báo bỏ qua điểm dừng trung gian"></p>

### Nhận chỉ dẫn từ thông báo Google Maps

Bật **Truy cập thông báo** cho WocaNav và cho phép Google Maps hiện thông báo dẫn đường. Trên **Trang chủ**, chọn **Google Maps**, để trống ô điểm đến rồi nhấn **Bắt đầu dẫn đường**. Trong Google Maps, chọn điểm đến, chọn xe máy và bắt đầu chuyến đi.

WocaNav đọc chỉ dẫn từ thông báo đang hoạt động. Thông tin trên vòng phụ thuộc vào nội dung Google Maps cung cấp. Chế độ này không sao chép màn hình hoặc toàn bộ đường tuyến của Google. Khi kết thúc, dừng dẫn đường trong cả hai ứng dụng.

### Chỉnh mặt hiển thị trên vòng

Mở **Tùy chỉnh giao diện → Bản đồ**. Bật **Hiện bản đồ trên vòng**, rồi chọn **Theo hướng đi** hoặc **Bắc ở trên**. Bạn có thể chọn **Sáng**, **Tối** hoặc **Tự động theo giờ**. Dùng **Cỡ & vị trí**, **Thông tin** và **Tay đeo** để chỉnh cách đọc chỉ dẫn. Các thay đổi áp dụng cho Chỉ đường.

<table>
<tr><th width="50%">Màu và hướng bản đồ</th><th width="50%">Dẫn đường ban đêm</th></tr>
<tr>
<td align="center"><img width="180" src="assets/ban-do.png" alt="Tùy chỉnh giao diện bản đồ trên vòng"></td>
<td align="center"><img width="180" src="assets/ban-dem.png" alt="Tuyến xe máy trên nền bản đồ tối"></td>
</tr>
</table>

### Chọn giọng nói và cảnh báo

1. Trong **Loại xe & giọng nói**, chọn đúng loại xe. Mở **Cảnh báo bằng giọng nói**, chọn lời nhắc và bật **Chỉ đọc khi có tai nghe/loa Bluetooth** nếu muốn. Kiểm tra âm lượng chỉ đường trước khi đi.
2. Trong **Tốc độ**, đặt ngưỡng báo vượt tốc độ và chọn báo camera trước 300, 500 hoặc 800 m. Ngưỡng này chỉ thay đổi thời điểm nhắc. Hãy đi theo giới hạn trên biển báo.
3. Chọn **Cảnh báo đường** để bật từng loại cảnh báo. Trong **Rung**, đặt số nhịp cho mỗi mốc và thử khi đang đỗ xe.
4. WocaNav lên lịch cập nhật dữ liệu camera hằng tuần khi có mạng không tính phí và pin không yếu. Chọn **Cập nhật ngay** nếu cần tải bằng mạng hiện tại.

### Nhận thông báo và cuộc gọi

Mở **Thông báo & cuộc gọi → Chọn ứng dụng gửi thông báo**, rồi chọn Zalo hoặc ứng dụng SMS. Bật **Giữ kết nối với vòng** để nhận tin ngoài chuyến đi. Bật **Chỉ báo cuộc gọi** để giảm phân tâm khi dẫn đường.

Bật **Báo cuộc gọi đến** và **Từ chối cuộc gọi từ vòng** nếu cần. Android có thể hạn chế thao tác tắt chuông. Các nút này dành cho cuộc gọi di động, không điều khiển cuộc gọi Zalo.

<details>
<summary>Xem màn hình chọn thông báo và quyền cuộc gọi</summary>
<p align="center"><img width="240" src="assets/thong-bao.png" alt="Công tắc giữ kết nối và các quyền cuộc gọi"></p>
</details>

<a name="hoi-dap"></a>
## Câu hỏi thường gặp và xử lý sự cố

<details>
<summary><strong>Vì sao vòng đã ghép đôi nhưng WocaNav không kết nối được?</strong></summary>

Ghép đôi trong Android chỉ là bước đầu. Kiểm tra Bluetooth, quyền Thiết bị ở gần và khóa của đúng vòng. Buộc dừng Mi Fitness. Trên một số máy Xiaomi, Xiaomi Interconnectivity có thể đang giữ kết nối. Tạm ngắt kết nối liên thiết bị nếu cần, rồi vào WocaNav, chọn Làm mới và kết nối lại. Nếu vẫn không xác thực được sau khi ghép đôi lại, hãy nhập nhật ký mới nhất của chính vòng đó.
</details>

<details>
<summary><strong>Bản đồ đứng yên hoặc chỉ còn nền trống thì sao?</strong></summary>

Dừng xe ở nơi an toàn. Đóng thông báo đang hiển thị trên điện thoại hoặc vòng. Việc gửi ảnh có thể tạm dừng trong lúc báo cuộc gọi hoặc chờ thông báo được xóa. Sau khoảng 10 giây không nhận được ảnh mới, Chỉ đường có thể bỏ nền cũ trong khi mũi tên vẫn cập nhật.

Kiểm tra GPS, mạng, Bluetooth và tùy chọn Hiện bản đồ trên vòng. Mở lại Chỉ đường từ Kết nối → Khởi chạy. Nếu cả tốc độ và chỉ dẫn đều ngừng cập nhật, kiểm tra quyền chạy nền và kết nối lại vòng.
</details>

<details>
<summary><strong>HyperOS báo từ chối cấp quyền đọc thông báo?</strong></summary>

Mở thông tin WocaNav trong Cài đặt, nhấn ⋮ và chọn Cho phép cài đặt bị hạn chế nếu bạn tin cậy nguồn APK. Sau đó quay lại Truy cập thông báo để bật WocaNav. Quyền hiện thông báo thông thường không cấp quyền đọc chỉ dẫn Google Maps. Tên và vị trí mục có thể khác tùy phiên bản hệ điều hành.
</details>

<details>
<summary><strong>Vì sao có thông báo giới hạn 200 km?</strong></summary>

Khi máy chủ tính tuyến trả về lỗi quãng đường quá xa, WocaNav hiện mức 200 km. Bạn có thể chọn điểm nghỉ và tính từng chặng riêng, hoặc dùng Google Maps cho cả hành trình. Giới hạn này áp dụng cho yêu cầu tính tuyến, không giới hạn thời gian kết nối vòng.
</details>

<details>
<summary><strong>Làm sao giảm hao pin trên điện thoại và vòng?</strong></summary>

Tắt Giữ sáng điện thoại khi dẫn đường, giảm độ sáng vòng và tắt màn hình luôn sáng nếu không cần. Khi đến nơi, hãy kết thúc chuyến đi để dừng theo dõi GPS. Chế độ giữ kết nối để nhận thông báo không cần GPS. Bạn có thể tắt cả chế độ này khi không dùng vòng.
</details>

<a name="kien-truc"></a>
## Kiến trúc

Điện thoại xử lý vị trí, dựng ảnh bản đồ và gửi chỉ dẫn. Vòng chạy ứng dụng nhanh **Chỉ đường** trên Xiaomi Vela. Liên kết hai chiều dùng Bluetooth Classic qua SPP (RFCOMM).

```mermaid
flowchart LR
  subgraph Nguon["Nguồn dữ liệu"]
    GPS["GPS của điện thoại"]
    GM["Thông báo Google Maps, Zalo và SMS"]
    Search["Photon và Nominatim"]
    Route["Valhalla · FOSSGIS"]
    Tile["OpenFreeMap"]
    OSM["Overpass và nguồn camera"]
  end
  subgraph Phone["Điện thoại Android"]
    UI["WocaNav · Jetpack Compose"]
    Listener["MapsListener"]
    Nav["NavService · Dẫn đường và cảnh báo"]
    DB["CameraWorker và cơ sở dữ liệu"]
    Map["MapLibre · Dựng bản đồ"]
    TTS["Giọng đọc tiếng Việt"]
    Link["BandLink · Kết nối và đồng bộ giờ"]
  end
  GPS --> Nav
  GM --> Listener --> Nav
  Search --> UI --> Nav
  Route --> Nav
  Tile --> Map
  OSM --> DB --> Nav
  Nav --> TTS
  Nav --> Map --> Link
  Nav <--> Link
  Link <--> SPP["Bluetooth SPP"]
  SPP <--> Band["Xiaomi Smart Band 10 · Chỉ đường và thông báo"]
```

**Bố cục cây mã nguồn** khi đặt hai dự án cạnh nhau

| Thư mục | Vai trò |
| --- | --- |
| `android/app/src/main/java/com/wocami/wocanav/` | Giao diện Compose, dịch vụ nền và xử lý thông báo. |
| `…/nav/` và `…/data/` | Tìm tuyến, theo dõi hành trình, quy tắc tốc độ, lưu và cập nhật dữ liệu. |
| `…/band/` và `…/protocol/` | Kết nối, xác thực, đồng bộ giờ và truyền gói cài lên vòng. |
| `android/app/src/main/assets/band/` | Gói Chỉ đường được đóng kèm APK. |
| `band-app/src/pages/nav/` | Giao diện, xử lý chỉ dẫn và nhận từng ảnh bản đồ trên vòng. |
| `assets/` và `docs/` | Ảnh, video của README và trang giới thiệu GitHub Pages. |

<a name="bien-dich"></a>
## Build từ mã nguồn

Các lệnh dưới đây dùng **PowerShell**, chạy từ thư mục chứa cả `android/` và `band-app/`. Bản nháp tài liệu này không chứa hai dự án nguồn.

Chuẩn bị JDK 17, Android SDK Platform 35, Node.js 18 trở lên và npm. Cấu hình đường dẫn Android SDK trên máy. Dùng cấu hình ký cục bộ của riêng bạn cho ứng dụng Vela và bản Android thử nghiệm. Nếu bản sao nguồn thiếu cấu hình ký, hãy thiết lập trước khi chạy các lệnh dưới đây.

**Dựng Chỉ đường trước** để Gradle có thể đóng gói phiên bản mới cùng APK.

```powershell
Set-Location .\band-app
npm ci
npm run release
Set-Location ..
```

**Dựng WocaNav trên Android** bằng Gradle Wrapper.

```powershell
Set-Location .\android
.\gradlew assembleDebug
Set-Location ..
```

Tác vụ `copyBandApp` lấy gói phát hành phù hợp mới nhất trong `band-app/dist/` và chép thành `chiduong.rpk` trước khi dựng APK. Nếu Gradle báo không tìm thấy RPK, kiểm tra lại bước đầu. APK thử nghiệm nằm ở `android/app/build/outputs/apk/debug/app-debug.apk`.

<a name="ghi-cong"></a>
<a name="viec-mo"></a>
## Việc còn để ngỏ cho người phát triển tiếp

- **Tay đeo → Đảo chiều:** điện thoại đã gửi trường `hand: 1`, nhưng nền tảng ứng dụng của vòng (Vela) không hỗ trợ CSS `transform: rotate`. Gợi ý: khi đảo chiều, điện thoại vẽ toàn bộ màn hình vòng thành một ảnh, xoay 180° rồi gửi qua đường ảnh bản đồ có sẵn. Ghi chú chi tiết nằm trong `android/BRIEF-flip-later.md`.
- **Độ sáng:** gọi `@system.brightness` (`setValue`/`setMode`) làm Xiaomi Smart Band 10 khởi động lại. Tùy chọn vẫn còn trên điện thoại nhưng vòng bỏ qua. Cần tìm cách an toàn hơn.

## Nguồn dữ liệu và ghi công

| Nguồn | Vai trò và điều kiện sử dụng |
| --- | --- |
| © [Cộng đồng OpenStreetMap](https://www.openstreetmap.org/copyright) | Dữ liệu đường và điểm trên bản đồ theo [ODbL](https://opendatacommons.org/licenses/odbl/1-0/). Giữ ghi công và tuân thủ nghĩa vụ chia sẻ cùng điều kiện khi phân phối cơ sở dữ liệu phái sinh. |
| [OpenFreeMap](https://openfreemap.org/) · © [OpenMapTiles](https://openmaptiles.org/) | Bản đồ nền sáng và tối. Giữ ghi công trên bản đồ, ảnh và video. Xem điều kiện tải ngoại tuyến trong phần hỏi đáp của OpenFreeMap. |
| [MapLibre Native](https://github.com/maplibre/maplibre-native) | Dựng bản đồ trên Android. Giữ thông báo bản quyền và [giấy phép của thư viện](https://github.com/maplibre/maplibre-native/blob/main/LICENSE.md) khi phân phối. |
| [Valhalla và FOSSGIS](https://github.com/valhalla/valhalla#demo-server) | Tính tuyến xe máy. Máy chủ thử nghiệm dùng chung có giới hạn lưu lượng. Trước khi phân phối rộng, xem hướng dẫn thông báo dự án và nhận diện ứng dụng bằng `X-Client-Id`. |
| [Photon của komoot](https://github.com/komoot/photon#demo-server) | Tìm địa điểm. Máy chủ thử nghiệm chỉ dành cho truy vấn thưa. Hãy tự vận hành dịch vụ khi cần tìm thường xuyên. |
| [Nominatim](https://operations.osmfoundation.org/policies/nominatim/) | Tìm dự phòng. Máy chủ công cộng cho phép tối đa một yêu cầu mỗi giây cho toàn ứng dụng. Cần nhận diện ứng dụng, lưu kết quả và tránh truy vấn theo từng phím gõ. |
| [Overpass API](https://dev.overpass-api.de/overpass-doc/en/preface/commons.html) | Lấy dữ liệu đường, camera và điểm cần chú ý theo khu vực. Tái sử dụng dữ liệu đã lưu và tránh truy vấn lớn lặp lại trên máy chủ chung. |

Phần tính giới hạn tham khảo [Thông tư 38/2024/TT-BGTVT](https://vanban.chinhphu.vn/?classid=1&docid=211873&orggroupid=4&pageid=27160). Đây là cách ứng dụng ước tính khi dữ liệu đường chưa đầy đủ. Hãy căn cứ vào biển báo và quy định hiện hành.

Các nguồn camera bổ sung có điều kiện sử dụng riêng. Bản tài liệu này không phân phối các bộ dữ liệu camera.

Giấy phép MIT của mã nguồn không thay thế giấy phép dữ liệu, phông chữ hoặc điều khoản dịch vụ. Giao diện trang giới thiệu dùng Be Vietnam Pro và Nunito theo [SIL Open Font License](docs/assets/OFL.txt).

<a name="rieng-tu"></a>
## Quyền riêng tư

- **Không cần tài khoản WocaNav.** Ứng dụng đọc nhật ký Mi Fitness ngay trên điện thoại và lưu khóa vòng dưới dạng mã hóa AES-GCM với khóa bảo vệ do Android Keystore quản lý. WocaNav không tải tệp nhật ký hoặc khóa vòng lên máy chủ.
- **Thông báo do bạn chọn** được chuyển trực tiếp đến vòng qua Bluetooth. Quyền danh bạ phục vụ tra tên người gọi trên điện thoại. Địa điểm gần đây được lưu trên máy.
- **Tính năng trực tuyến cần gửi dữ liệu.** Dịch vụ tìm kiếm có thể nhận từ khóa và vị trí gần bạn. Máy chủ tính tuyến nhận tọa độ điểm đi, điểm dừng và điểm đến. Dịch vụ bản đồ và dữ liệu đường nhận yêu cầu theo khu vực. Mở liên kết Google Maps cũng có thể cần kết nối với Google.
- Tệp ZIP gốc vẫn có thể nằm trong thư mục tải xuống. Hãy bảo quản riêng hoặc xóa khi không còn cần. Kiểm tra kỹ ảnh chụp và nhật ký chẩn đoán trước khi chia sẻ.

<a name="an-toan"></a>
## Miễn trừ trách nhiệm

WocaNav là dự án cá nhân độc lập, không liên kết với Xiaomi. Màn hình trên vòng chỉ hỗ trợ định hướng. Luôn tập trung quan sát đường, tuân thủ luật giao thông và dừng xe ở nơi an toàn trước khi thao tác. Chỉ dùng thiết bị âm thanh khi được phép và bảo đảm bạn vẫn nghe được tín hiệu xung quanh.

GPS có thể nhận nhầm đường. Vị trí camera, giới hạn tốc độ và cảnh báo giao thông có thể thiếu, chậm hoặc sai.

<a name="giay-phep"></a>
## Giấy phép

Mã nguồn WocaNav được phát hành theo [giấy phép MIT](LICENSE).

`Copyright (c) 2026 Woca Tech`

Phát triển bởi **[Woca Tech](https://www.facebook.com/share/1G5qNjpzZh/)**, chuyên chia sẻ mã nguồn hay và công nghệ hay.

<a name="ung-ho"></a>
## ☕ Mời mình một ly cà phê

Nếu WocaNav giúp ích cho bạn trên những chuyến đi, và bạn muốn mời mình một ly cà phê, mình xin trân trọng cảm ơn.

Hoàn toàn tự nguyện. WocaNav vẫn miễn phí và mở mã nguồn trọn vẹn, dù bạn có ủng hộ hay không. Một lời góp ý, một lượt báo lỗi hay một ngôi sao cho dự án cũng đã là món quà quý với mình rồi.

<p align="center">
  <img src="assets/donate-qr.png" alt="Mã VietQR ủng hộ tác giả" width="300">
</p>

<p align="center"><sub>Quét bằng ứng dụng ngân hàng bất kỳ hỗ trợ VietQR / Napas 247.</sub></p>
