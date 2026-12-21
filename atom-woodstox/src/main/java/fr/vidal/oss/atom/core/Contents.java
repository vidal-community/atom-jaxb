package fr.vidal.oss.atom.core;

import java.util.Objects;

public class Contents {

    public final static Contents EMPTY = builder().build();

    private final ContentType type;
    private final String contents;

    private Contents(ContentType type, String contents) {
        this.type = type;
        this.contents = contents;
    }

    public static Builder builder() {
        return new Builder();
    }

    public ContentType getType() {
        return type;
    }

    public String getContents() {
        return contents;
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, contents);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (obj == null || getClass() != obj.getClass()) {
            return false;
        }
        final Contents other = (Contents) obj;
        return Objects.equals(this.type, other.type)
            && Objects.equals(this.contents, other.contents);
    }

    @Override
    public String toString() {
        return "Contents{" +
            "type=" + type +
            ", contents='" + contents + '\'' +
            '}';
    }

    public static class Builder {

        private ContentType type;
        private String contents;

        public Builder withType(ContentType type) {
            this.type = type;
            return this;
        }

        public Builder withContents(String contents) {
            this.contents = contents;
            return this;
        }

        public Contents build() {
            return new Contents(type, contents);
        }
    }
}
