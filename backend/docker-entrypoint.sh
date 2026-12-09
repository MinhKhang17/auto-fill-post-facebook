#!/bin/sh
# Chạy bằng root chỉ đủ lâu để sửa quyền thư mục dữ liệu, rồi hạ xuống user "kho".
#
# Vì sao cần: ./data, ./images, ./backup là thư mục trên máy chủ (bind mount).
# Chúng thường thuộc user của bạn (uid 1000) hoặc root, còn app chạy bằng
# uid 10001. Khi không ghi được file kho.mv.db, H2 KHÔNG báo lỗi lúc khởi động
# mà lặng lẽ mở database ở chế độ CHỈ ĐỌC, rồi mọi thao tác lưu/xoá đều hỏng
# ("The database is read only").
set -e

APP_USER=kho
DIRS="/app/data /app/images /app/backup"

if [ "$(id -u)" = "0" ]; then
  for d in $DIRS; do
    mkdir -p "$d"
    # Chỉ chown khi có file/thư mục chưa thuộc kho, để khởi động nhanh khi kho ảnh lớn
    if [ -n "$(find "$d" \! -user "$APP_USER" -print -quit 2>/dev/null)" ]; then
      echo "[entrypoint] Sửa quyền $d cho user $APP_USER"
      chown -R "$APP_USER:$APP_USER" "$d"
    fi
  done
  # Xoá file khoá cũ nếu container trước bị tắt đột ngột (chỉ có một tiến trình dùng DB)
  rm -f /app/data/*.lock.db
  exec setpriv --reuid="$APP_USER" --regid="$APP_USER" --init-groups "$0" "$@"
fi

# Từ đây chạy bằng user kho: kiểm tra lần cuối, báo lỗi rõ ràng thay vì để H2 chỉ đọc
for d in $DIRS; do
  if ! touch "$d/.write-test" 2>/dev/null; then
    echo "[entrypoint] LỖI: user $(id -un) (uid $(id -u)) không ghi được vào $d." >&2
    echo "[entrypoint] Trên máy chủ chạy: sudo chown -R 10001:10001 data images backup" >&2
    exit 1
  fi
  rm -f "$d/.write-test"
done
if [ -e /app/data/kho.mv.db ] && [ ! -w /app/data/kho.mv.db ]; then
  echo "[entrypoint] LỖI: /app/data/kho.mv.db chỉ đọc. Chạy: sudo chown -R 10001:10001 data && chmod u+w data/kho.mv.db" >&2
  exit 1
fi

exec java $JAVA_OPTS -jar /app/app.jar "$@"
