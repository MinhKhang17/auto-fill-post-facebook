package com.khohang.template;

import org.springframework.stereotype.Component;

@Component
public class TemplateMapper {

    public TemplateDtos.Item toItem(Template t) {
        int chars = (t.getTitle() == null ? 0 : t.getTitle().length())
                + (t.getHashtags() == null || t.getHashtags().isBlank()
                   ? 0 : t.getHashtags().length() + 1);

        return new TemplateDtos.Item(
                t.getId(), t.getProductId(), t.getTitle(), t.getHashtags(),
                t.isEnabled(), t.getUsedCount(), t.getLastUsedAt(), chars);
    }
}
