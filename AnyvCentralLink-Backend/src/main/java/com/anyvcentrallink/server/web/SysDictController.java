package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SysDictDataEntity;
import com.anyvcentrallink.server.entity.SysDictTypeEntity;
import com.anyvcentrallink.server.repository.SysDictDataRepository;
import com.anyvcentrallink.server.repository.SysDictTypeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** 字典管理（若依 sys_dict_type / sys_dict_data）。 */
@RestController
@RequestMapping("/api/system/dicts")
@RequiredArgsConstructor
public class SysDictController {

    private final SysDictTypeRepository typeRepo;
    private final SysDictDataRepository dataRepo;

    @GetMapping("/types")
    public List<SysDictTypeEntity> types() {
        return typeRepo.findAllByOrderByDictIdAsc();
    }

    @PostMapping("/types")
    public SysDictTypeEntity createType(@RequestBody SysDictTypeEntity body) {
        body.setDictId(null);
        if (body.getDictType() == null || body.getDictType().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "字典类型不能为空");
        }
        if (body.getStatus() == null) body.setStatus("0");
        body.setCreateTime(TimeUtil.now());
        return typeRepo.save(body);
    }

    @PutMapping("/types/{id}")
    public SysDictTypeEntity updateType(@PathVariable Integer id, @RequestBody SysDictTypeEntity body) {
        SysDictTypeEntity existing = typeRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "字典类型不存在: " + id));
        body.setDictId(existing.getDictId());
        body.setCreateTime(existing.getCreateTime());
        body.setCreateBy(existing.getCreateBy());
        body.setUpdateTime(TimeUtil.now());
        return typeRepo.save(MergeUtil.copyNonNull(body, existing));
    }

    @DeleteMapping("/types/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteType(@PathVariable Integer id) {
        typeRepo.findById(id).ifPresent(type -> {
            dataRepo.deleteByDictType(type.getDictType());
            typeRepo.deleteById(id);
        });
    }

    @GetMapping("/data")
    public List<SysDictDataEntity> data(@RequestParam String dictType) {
        return dataRepo.findByDictTypeOrderByDictSortAscDictCodeAsc(dictType);
    }

    @PostMapping("/data")
    public SysDictDataEntity createData(@RequestBody SysDictDataEntity body) {
        body.setDictCode(null);
        if (body.getDictType() == null || body.getDictType().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "字典类型不能为空");
        }
        if (body.getStatus() == null) body.setStatus("0");
        if (body.getDictSort() == null) body.setDictSort(0);
        body.setCreateTime(TimeUtil.now());
        return dataRepo.save(body);
    }

    @PutMapping("/data/{id}")
    public SysDictDataEntity updateData(@PathVariable Integer id, @RequestBody SysDictDataEntity body) {
        SysDictDataEntity existing = dataRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "字典数据不存在: " + id));
        body.setDictCode(existing.getDictCode());
        body.setCreateTime(existing.getCreateTime());
        body.setCreateBy(existing.getCreateBy());
        body.setUpdateTime(TimeUtil.now());
        return dataRepo.save(MergeUtil.copyNonNull(body, existing));
    }

    @DeleteMapping("/data/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteData(@PathVariable Integer id) {
        dataRepo.deleteById(id);
    }
}
