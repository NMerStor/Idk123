# Chess Assistant

Ứng dụng Android gộp **OpenCheps** (đọc bàn cờ + Stockfish 18) và **YTXTube** (xem video / nghe nhạc) trong một app.

- Nút nổi hình tròn (avatar); chạm để mở bảng điều khiển có nút X: tùy chọn cờ + điều khiển nhạc/video (tiếp theo, phát/dừng, chỉ âm thanh, mở tab Nhạc).
- Nhận diện bàn cờ viết lại (`vision/BoardGridFinder.java`): tự động chạy trước; nút **Chỉnh bàn cờ** để kéo/nhích từng pixel, lưu khung thủ công làm dự phòng hoặc chỉ dùng thủ công.
- Giao diện YTXTube đã bỏ liquid glass, dùng tông cyan đơn giản.
- Hiệu chuẩn lần đầu cần thế cờ ban đầu.

Build: GitHub Actions (`.github/workflows/android.yml`) tải Stockfish 18 vào `jniLibs` rồi chạy `./gradlew :app:assembleDebug`.
