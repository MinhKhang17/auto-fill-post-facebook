package com.khohang.setting;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** Bảng khoá-giá trị cho các cài đặt sửa được từ UI. */
@Entity
@Table(name = "setting")
@Getter
@Setter
public class Setting {

    @Id
    @Column(name = "setting_key", length = 50)
    private String key;

    @Column(name = "setting_value", length = 2000)
    private String value;

    public Setting() {
    }

    public Setting(String key, String value) {
        this.key = key;
        this.value = value;
    }
}
