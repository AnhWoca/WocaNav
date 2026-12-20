# Giao thức Xiaomi (Vela / Mi Band 10): tóm tắt từ mã Gadgetbridge

Nguồn: Gadgetbridge nhánh `master` trên Codeberg, gói
`nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi`. Gadgetbridge dùng giấy phép AGPL-3.0:
chép mã của nó thì app cũng phải theo AGPL.
Những chỗ **chưa xác minh** được ghi rõ ở cuối tài liệu.

## 1. Khóa (auth key)

- Khóa là 32 ký tự hex lấy từ log Mi Fitness (trường `encryptKey`), tương đương **16 byte `secretKey`**.
- Gadgetbridge chấp nhận: 32 hex, `0x` + 32 hex, hoặc một chuỗi toàn số (thiết bị cũ không mã hóa).
- Ghép lại vòng với Mi Fitness thì khóa cũ mất hiệu lực.

## 2. Bắt tay (`XiaomiAuthService`, Command type = 1)

| Bước | Hướng | Subtype | Nội dung |
|---|---|---|---|
| 1 | Điện thoại → vòng | 26 (`CMD_NONCE`) | `auth.appVerify{ nonce = 16 byte ngẫu nhiên (phoneNonce) }` |
| 2 | Vòng → điện thoại | 26 | `auth.deviceVerify{ nonce (watchNonce), hmac }` |
| 3 | Điện thoại → vòng | 27 (`CMD_AUTH`) | `auth.appConfirm{ encryptedNonces, encryptedDeviceInfo }` |
| 4 | Vòng → điện thoại | 27 | Xác thực xong, các gói sau đều mã hóa |

Sinh khóa phiên:

```
K1  = HMAC-SHA256(key = phoneNonce || watchNonce, msg = secretKey)
out = T1 || T2  (64 byte),  Ti = HMAC-SHA256(K1, T(i-1) || "miwear-auth" || byte(i)),  T0 rỗng
decryptionKey   = out[0..16)
encryptionKey   = out[16..32)
decryptionNonce = out[32..36)
encryptionNonce = out[36..40)
```

- Kiểm tra vòng: `HMAC-SHA256(decryptionKey, watchNonce || phoneNonce) == deviceVerify.hmac`.
  Sai thì sai khóa và phải ngắt kết nối.
- `encryptedNonces = HMAC-SHA256(encryptionKey, phoneNonce || watchNonce)`.
- `encryptedDeviceInfo` = `CompanionDevice{ phoneApiLevel, phoneName, region, ... }`, mã hóa bằng AES-CCM với chỉ số 0.

Mã hóa các gói sau, có hai kiểu tùy khung truyền:

- **V2 (khung `a5 a5`)**: `AES/CTR/NoPadding`. Mã hóa dùng key = IV = `encryptionKey`, giải mã dùng key = IV = `decryptionKey`.
  Mỗi tin nhắn tạo cipher mới, không có bộ đếm.
- **V1 (BLE cũ)**: AES-CCM, tag 4 byte. Nonce 12 byte = `encryptionNonce(4) || 0(4) || index(4, LE)`,
  `index` tăng từ 1 theo mỗi gói gửi đi.

## 3. Đường truyền

`XiaomiSupport` chọn BLE hoặc SPP (Bluetooth Classic) theo `getConnectionType()` của coordinator từng máy.
**Band 10 dùng loại nào thì chưa xác minh.**

- **BLE V2**: service `0000fe95-0000-1000-8000-00805f9b34fb`, RX notify `0000005e-…`, TX write `0000005f-…`.
  Xin MTU 512, bật notify RX, rồi gửi gói *Session Config START*.
- **SPP**: UUID SPP chuẩn `00001101-…`. Gửi gói Version trước; nếu version ≥ 2 thì dùng khung V2.
- **Khung V2** (dùng chung cho BLE V2 và SPP V2):

```
a5 a5 | type (nibble thấp) | seq (1 byte) | len (u16 LE) | crc16 ARC trên payload (u16 LE) | payload
```

- `type`: 0 = NACK, 1 = ACK, 2 = SESSION_CONFIG, 3 = DATA.
- Mỗi gói DATA nhận được phải trả một ACK có cùng `seq`.
- Session config gồm opcode 1 (START) và các TLV: version `01.00.00`, kích thước gói tối đa `0xfc00`,
  `tx_win` 32, timeout 10000 ms. Vòng trả lời xong thì bắt đầu bắt tay ở mục 2.
- Payload DATA: `[channel][opcode][dữ liệu]`.
  - `channel`: 1 = protobuf (cả xác thực), 2 = data, 5 = activity.
  - `opcode`: 1 = plaintext (dùng cho xác thực, upload), 2 = encrypted (AES-CTR).

## 4. Lệnh protobuf

`XiaomiProto.Command { type, subtype, ...sub-message }`. `XiaomiSupport.handleCommandBytes` định tuyến theo `type`:

- 1: Auth
- 4: Watchface
- 20: Rpk (app Vela)
- 22: Data upload

## 5. Cài file `.rpk` (`XiaomiRpkService`, type 20)

Các subtype: `LIST=0`, `INSTALL=1`, `INSTALLED=2`, `DELETE=3`, `LAUNCH=4`, `LAUNCHED=6`, `SESSION_END=7`, `MESSAGE=8`.

1. Gửi `20/1` kèm `RpkInfo{ id = packageName, versionCode, size }`.
2. Vòng trả `20/1`. Giá trị `cmd == 0` nghĩa là đồng ý nhận file.
3. Gửi `22/0` (`DataUploadRequest{ type = 64 (RPK), md5, size }`).
   Vòng trả `DataUploadAck{ errno, chunkSize (mặc định 2048), resumePosition }`.
4. Ghép payload (little-endian):

   ```
   00 | type(1) | md5(16) | size(u32) | dữ liệu từ resumePosition | crc32(u32) của toàn bộ phần trước
   ```

5. Chia thành từng mảnh: `u16 totalParts | u16 part (bắt đầu từ 1) | tối đa chunkSize-4 byte`, gửi trên kênh data.
6. Vòng báo `20/2` (INSTALLED). Gọi `LIST` để làm mới danh sách app.

Loại upload khác: watchface = 16, firmware = 32, icon thông báo = 50.

## 6. Nhắn tin điện thoại ↔ app trên vòng

- **Điện thoại → app**:
  1. Gửi `20/4 LAUNCH{ id, sha }`.
  2. Đợi vòng báo `20/6 LAUNCHED`.
  3. Gửi một hoặc nhiều `20/8 MESSAGE{ app{ id, sha }, payload: bytes }`.
  4. Gửi `20/7 SESSION_END`.
- **Lỗi đã biết trên Band 9/10**: nếu app đã mở sẵn, vòng bỏ qua lệnh LAUNCH và không gửi `6`, nên tin nhắn bị kẹt.
  Bản vá của BandNav nhớ lần `6` gần nhất. Nếu sau 4 giây chưa nhận được `6` thì tự tạo `6` giả và gửi luôn.
  App mới nên xử lý trường hợp này ngay từ đầu.
- **App → điện thoại** (subtype 9 theo AstroBox/issue #7218): Gadgetbridge master **chưa xử lý**.
- Phía app Vela dùng module `system.interconnect` để nhận và gửi tin (tài liệu chính thức của Xiaomi).

## 7. Chưa xác minh

- Band 10 dùng BLE V2 hay SPP. Coordinator của Band 10 chưa đọc được.
- Số hiệu field trong `xiaomi.proto`. File không tải được; các tên field trên suy ra từ mã Java.
- Subtype 6/7 theo chiều ngược lại (vòng hỏi trạng thái app điện thoại) khác nhau giữa issue #7218 và mã master.

Bước đầu nên làm: viết công cụ nhỏ trên Android thử bắt tay với Band 10 bằng khóa của bạn.
Mục tiêu là in ra `Watch hmac` khớp, sau đó gửi `20/0 LIST` để xem danh sách app.
