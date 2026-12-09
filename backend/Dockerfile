# =====================================================================
# Kho Hàng FB — backend
# Build nhiều tầng: tầng 1 biên dịch, tầng 2 chỉ chứa JRE + jar.
# Ảnh cuối khoảng 250 MB, không mang Maven và mã nguồn theo.
# =====================================================================

# ---------- Tầng 1: biên dịch ----------
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /build

# Copy pom trước để tầng tải dependency được cache lại,
# sửa code mà không sửa pom thì không phải tải lại.
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline

COPY src ./src
# maven.test.skip: bỏ qua cả BIÊN DỊCH lẫn chạy test, để lỗi trong code test
# không làm hỏng việc build image. Chạy test riêng bằng: mvn test
RUN mvn -B -ntp clean package -Dmaven.test.skip=true \
 && mv target/*.jar /build/app.jar


# ---------- Tầng 2: chạy ----------
FROM eclipse-temurin:21-jre-noble

# fontconfig + font: BẮT BUỘC cho watermark.
# Graphics2D.drawString không có font sẽ ném lỗi trên ảnh JRE trần.
# tzdata để log hiện đúng giờ Việt Nam.
RUN apt-get update \
 && apt-get install -y --no-install-recommends \
      fontconfig \
      fonts-dejavu-core \
      tzdata \
 && rm -rf /var/lib/apt/lists/*

ENV TZ=Asia/Ho_Chi_Minh

# Chạy bằng người dùng thường, không phải root
RUN useradd --system --create-home --uid 10001 kho
WORKDIR /app

COPY --from=build /build/app.jar /app/app.jar
COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
# Bỏ \r phòng khi file bị lưu kiểu Windows (CRLF) — sh sẽ không chạy được
RUN sed -i 's/\r$//' /usr/local/bin/docker-entrypoint.sh \
 && chmod 755 /usr/local/bin/docker-entrypoint.sh

# Ba thư mục này phải là volume, nếu không thì xoá container là mất hết dữ liệu
RUN mkdir -p /app/data /app/images /app/backup /app/import \
 && chown -R kho:kho /app
VOLUME ["/app/data", "/app/images", "/app/backup"]

# KHÔNG đặt "USER kho" ở đây: entrypoint cần root vài giây để sửa quyền các
# thư mục mount từ máy chủ, rồi tự hạ xuống user kho (setpriv) trước khi chạy java.
EXPOSE 8081

# -Xmx256m: app CRUD nhỏ, mặc định JVM lấy 1/4 RAM máy là quá nhiều.
# SerialGC: ít overhead hơn G1 với heap nhỏ và ít core.
# headless: không có màn hình, nhưng ImageIO và Graphics2D vẫn chạy được.
ENV JAVA_OPTS="-Xmx256m -Xms128m -XX:+UseSerialGC -Djava.awt.headless=true"

HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
  CMD ["sh", "-c", "exec 3<>/dev/tcp/127.0.0.1/8081 && printf 'GET /api/health HTTP/1.0\\r\\n\\r\\n' >&3 && head -1 <&3 | grep -q 200"]

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
