# Chạy backend trên Ubuntu server bằng Docker

## Cài và chạy

```bash
sudo apt update && sudo apt install -y docker.io docker-compose-v2
sudo systemctl enable --now docker
sudo usermod -aG docker $USER      # rồi đăng xuất, đăng nhập lại

cd backend
mkdir -p data images backup import
docker compose up -d --build
docker compose logs -f
```

Kiểm tra:

```bash
curl http://localhost:8081/api/health
# {"status":"UP","version":"1.0.0","productCount":0,"assetCount":0}
```

Tự chạy khi khởi động máy: `restart: unless-stopped` trong compose cộng với
`systemctl enable docker` là đủ, không cần viết service systemd riêng.

## Lỗi "The database is read only" khi lưu/xoá

App trong container chạy bằng user `kho` (uid 10001). Nếu file `data/kho.mv.db`
không ghi được với uid đó (thư mục do bạn hoặc root tạo, file copy từ máy khác,
hoặc mount có `:ro`), H2 vẫn khởi động nhưng mở database ở chế độ **chỉ đọc**,
nên mọi thao tác lưu/xoá đều báo lỗi.

Từ bản này, `docker-entrypoint.sh` tự sửa quyền `data`, `images`, `backup` mỗi
lần container khởi động, và dừng hẳn với thông báo rõ ràng nếu vẫn không ghi được.
Chỉ cần build lại:

```bash
docker compose down
docker compose up -d --build
docker compose logs --tail=30 kho-backend   # thấy "Sửa quyền ..." là đã sửa
```

Sửa tay (nếu đang chạy image cũ):

```bash
sudo chown -R 10001:10001 data images backup
docker compose restart
```

Không thêm `:ro` cho `data`, `images`, `backup` trong `docker-compose.yml`, và
không thêm `ACCESS_MODE_DATA=r` vào `SPRING_DATASOURCE_URL`.

## Gọi từ máy khác trong mạng LAN

```bash
ip addr show | grep "inet 192.168"      # lấy IP của server
sudo ufw allow from 192.168.0.0/16 to any port 8081 proto tcp
```

**Tuyệt đối không mở port 8081 ra Internet.** Backend không có đăng nhập.
Muốn vào từ ngoài nhà thì dùng Tailscale, đừng port forward.

Đặt IP tĩnh cho server trong router (DHCP reservation). IP đổi là mọi thứ đứt.

## Phía extension phải sửa một chỗ

Trang Facebook chạy HTTPS. Content script gọi sang `http://192.168.x.x:8081`
sẽ bị Chrome chặn vì mixed content — `http://localhost` được miễn, IP thì không.

Hai việc cần làm:

1. Thêm IP server vào `host_permissions` trong `manifest.json`:
   ```json
   "host_permissions": [
     "https://*.facebook.com/*",
     "http://localhost:8081/*",
     "http://192.168.1.50:8081/*"
   ]
   ```
2. Chuyển việc tải byte ảnh sang `background.js`. Service worker của extension
   không bị chặn mixed content, content script thì bị. Hiện `content.js` tự
   `fetch(rawUrl)` — chỗ đó phải đổi thành nhờ background tải rồi truyền bytes về.

Chạy trên cùng một máy với trình duyệt thì không cần sửa gì.

## Ba điều khác biệt khi chạy trong Docker

**1. `POST /api/assets/open-folder` sẽ trả `ok: false`.**
Container không có desktop nên `Desktop.getDesktop()` không dùng được. Response
vẫn trả `path` để popup hiện đường dẫn cho bạn tự mở. Đây là hành vi đã thiết kế,
không phải lỗi.

**2. `import-folder` chỉ thấy thư mục đã mount.**
`APP_IMPORT_ALLOWED_ROOTS_0=/app/import` nên chỉ `/app/import` được phép. Muốn
import ảnh thì copy vào `./import` trên máy chủ, rồi nhập đường dẫn `/app/import`
trong giao diện — không phải đường dẫn trên máy chủ.

**3. Watermark cần font.**
Dockerfile đã cài `fontconfig` và `fonts-dejavu-core`. Thiếu hai gói này thì
`Graphics2D.drawString` ném lỗi và watermark chết. Đừng bỏ ra khi tối giản ảnh.

## Sao lưu

`POST /api/backup` ghi file zip vào `/app/backup`, tức `./backup` trên máy chủ.

Thêm cron hằng ngày:

```bash
crontab -e
0 2 * * * curl -s -X POST http://localhost:8081/api/backup >> /var/log/kho-backup.log 2>&1
```

Dữ liệu cần giữ chỉ gồm `./data` (file H2) và `./images`. Nén hai thư mục đó là
sao lưu đủ.

## Lệnh hay dùng

```bash
docker compose ps
docker compose logs -f --tail=100
docker compose restart
docker compose up -d --build        # sau khi sửa code
docker stats kho-backend            # xem RAM thực dùng
docker compose exec kho-backend ls -la /app/images
```
