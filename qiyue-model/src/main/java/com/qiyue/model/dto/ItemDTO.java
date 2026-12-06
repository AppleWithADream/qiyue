package com.qiyue.model.dto;

import lombok.Data;

/**
 * 新增/修改装备实例的入参
 */
@Data
public class ItemDTO {

    /** 装备id，修改时必填，新增时不用传 */
    private Long id;

    /** 所属型号id */
    private Long modelId;

    /** 序列号，一台机器一个，不能重复 */
    private String serialNo;

    /** 成色：1全新 2良好 3一般 4有瑕疵 */
    private Integer itemCondition;

    /** 状态：1可租 2维修中 3停租 */
    private Integer status;
}
