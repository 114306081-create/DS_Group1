package com.example.demo.model;

public class Keywords {
    public String name;
    public double weight;
    // true：只看「有沒有出現」，不按次數累加（用於藝人名、地點這類每頁都會重複很多次的詞）
    public boolean presenceOnly = false;

    public Keywords(String name, double weight) {
        this.name = name;
        this.weight = weight;
    }

    public Keywords(String name, double weight, boolean presenceOnly) {
        this(name, weight);
        this.presenceOnly = presenceOnly;
    }

    @Override
    public String toString() {
        return "[" + name + ", " + weight + "]";
    }
}