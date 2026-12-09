package com.khohang.content;

import com.khohang.common.exception.SpintaxUnbalancedException;
import org.springframework.stereotype.Component;
import java.util.Random;

/**
 * Giải {a|b|c} -> chọn ngẫu nhiên một nhánh. Hỗ trợ lồng nhau.
 *
 * LƯU Ý: lớp này KHÔNG biết gì về placeholder {{ten}}. ContentService phải che
 * placeholder trước khi gọi vào đây — nếu không, {{ten}} sẽ bị hiểu là hai cặp
 * Spintax lồng nhau và biến thành "ten".
 */
@Component
public class SpintaxParser {

    private static final int MAX_ITERATIONS = 10_000;

    public String render(String input, Random rnd) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        validate(input);

        StringBuilder s = new StringBuilder(input);
        int guard = 0;

        while (true) {
            int close = s.indexOf("}");
            if (close < 0) {
                break;
            }
            // cặp TRONG CÙNG NHẤT: dấu } đầu tiên, và dấu { gần nhất trước nó
            int open = s.lastIndexOf("{", close);
            if (open < 0) {
                break;
            }

            String inner = s.substring(open + 1, close);
            String[] options = inner.split("\\|", -1);   // -1 để giữ nhánh rỗng
            String chosen = options[rnd.nextInt(options.length)];

            s.replace(open, close + 1, chosen);

            if (++guard > MAX_ITERATIONS) {
                break;
            }
        }
        return s.toString();
    }

    public String render(String input) {
        return render(input, new Random());
    }

    /** { tăng, } giảm, không bao giờ âm, cuối chuỗi phải bằng 0. */
    public void validate(String input) {
        if (input == null) {
            return;
        }
        int depth = 0;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth < 0) {
                    throw new SpintaxUnbalancedException(i);
                }
            }
        }
        if (depth != 0) {
            throw new SpintaxUnbalancedException(input.length());
        }
    }
}
