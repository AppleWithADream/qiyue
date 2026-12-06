package com.qiyue.model.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 对账结果
 */
@Data
public class ReconcileResultVO {

    /** 对账项目名称 */
    private String checkName;

    /** 检查了多少条数据 */
    private Integer totalChecked;

    /** 发现多少条异常 */
    private Integer abnormalCount;

    /** 是否全部正常 */
    private Boolean healthy;

    /** 异常明细 */
    private List<String> details = new ArrayList<>();

    /**
     * 添加一条异常
     *
     * @param detail 异常描述
     */
    public void addAbnormal(String detail) {
        this.details.add(detail);
    }
}
