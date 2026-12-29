package com.web.manage.common.controller;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.google.gson.Gson;
import com.web.manage.common.domain.PageingVO;
import com.web.manage.common.domain.ReturnDataVO;
import com.web.manage.common.domain.SessionVO;
import com.web.manage.common.service.CommonService;
import com.web.manage.common.service.TotalCodeListFilterParser;
import com.web.manage.loan.domain.LoanMstVO;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

@Controller
@RequestMapping(value="/common/")
public class CommonController {
    
    @Autowired
    private CommonService commonService;

    /**
	 * 화면에 쓸 전체 코드 목록 가져오기
	 * @param hashmapParam
	 * @return json
	 */
	@RequestMapping(value="/totalCodelist")
	public @ResponseBody ReturnDataVO totalCodelist(@RequestParam HashMap<String, String> hashmapParam){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		ReturnDataVO result = new ReturnDataVO();
		try {
			Map<String, Object> codeListFilter = TotalCodeListFilterParser.parse(hashmapParam.get("code_grp_cd"));
			list = commonService.getTotalCodelist(new HashMap<>(codeListFilter));
			result.setResultCode("S000");
			result.setData(list);
		} catch (IllegalArgumentException e) {
			result.setResultMsg("Invalid code-list filter");
			result.setResultCode("S999");
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}
 

	@RequestMapping(value="getUserAuthGroupList")
	public @ResponseBody ReturnDataVO getUserAuthGroupList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		SessionVO member = (SessionVO) session.getAttribute("S_USER");
        hashmapParam.put("userCorpCd", member.getUserCorpCd());
        hashmapParam.put("userCorpType", member.getUserCorpType());
		hashmapParam.put("userAuthGrpCd", member.getAuthGrpCd());			 
		
		System.out.println("hashmapParam : " + hashmapParam);

		ReturnDataVO result = new ReturnDataVO();
		try {
			list = commonService.getUserAuthGroupList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="getCreditCorpList")
	public @ResponseBody ReturnDataVO getCreditCorpList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		SessionVO member = (SessionVO) session.getAttribute("S_USER");
        hashmapParam.put("userCorpCd", member.getUserCorpCd());
        hashmapParam.put("userCorpType", member.getUserCorpType());
		System.out.println("hashmapParam : " + hashmapParam);
		ReturnDataVO result = new ReturnDataVO();
		try {
			list = commonService.getCreditCorpList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="getOpCorpList")
	public @ResponseBody ReturnDataVO getOpCorpList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		SessionVO member = (SessionVO) session.getAttribute("S_USER");
        hashmapParam.put("userCorpCd", member.getUserCorpCd());
        hashmapParam.put("userCorpType", member.getUserCorpType());
		System.out.println("hashmapParam : " + hashmapParam);
		ReturnDataVO result = new ReturnDataVO();
		try {
			list = commonService.getOpCorpList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="getChainVanList")
	public @ResponseBody ReturnDataVO getChainVanList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		SessionVO member = (SessionVO) session.getAttribute("S_USER");
        hashmapParam.put("userCorpCd", member.getUserCorpCd());
        hashmapParam.put("userCorpType", member.getUserCorpType());
		System.out.println("hashmapParam : " + hashmapParam);
		ReturnDataVO result = new ReturnDataVO();
		try {
			list = commonService.getChainVanList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="getChainCardList")
	public @ResponseBody ReturnDataVO getChainCardList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		SessionVO member = (SessionVO) session.getAttribute("S_USER");
        hashmapParam.put("userCorpCd", member.getUserCorpCd());
        hashmapParam.put("userCorpType", member.getUserCorpType());
		System.out.println("hashmapParam : " + hashmapParam);
		ReturnDataVO result = new ReturnDataVO();
		try {
			list = commonService.getChainCardList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="getChainCardRegList")
	public @ResponseBody ReturnDataVO getChainCardRegList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		SessionVO member = (SessionVO) session.getAttribute("S_USER");
        hashmapParam.put("userCorpCd", member.getUserCorpCd());
        hashmapParam.put("userCorpType", member.getUserCorpType());
		System.out.println("hashmapParam : " + hashmapParam);
		ReturnDataVO result = new ReturnDataVO();
		try {
			list = commonService.getChainCardRegList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="/getChainList")
	public @ResponseBody ReturnDataVO getChainList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		ReturnDataVO result = new ReturnDataVO();
		System.out.println("hashmapParam : " + hashmapParam);
		try {
			list = commonService.getChainList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="/getChainSchList")
	@ResponseBody
	public List<HashMap<String, Object>> getChainSchList(@RequestParam String keyword, HttpSession session){
		System.out.println("hashmapParam : " + keyword);
		return commonService.getChainSchList(keyword);
	}


	@RequestMapping(value="/getLinkChainList")
	public @ResponseBody String getLinkChainList(@RequestBody HashMap<String, Object> hashmapParam, HttpSession session) {
        HashMap<String, Object> hashmapResult = new HashMap<String, Object>();
        List<HashMap<String, Object>> list = new ArrayList<HashMap<String, Object>>();
        Gson gson = new Gson();        
        String jString = null;
        try {
            PageingVO pageing = new PageingVO();
            pageing.setPageingVO(hashmapParam);
            
            if (pageing.getOrder() != null && !pageing.getOrder().isEmpty()) {
                int ordCol = Integer.parseInt(String.valueOf(pageing.getOrder().get(0).get("column")));
                Object requestedColumn = pageing.getColumns().get(ordCol).get("data");
                hashmapParam.put("sortColumn", getLinkChainSortColumn(requestedColumn));
                hashmapParam.put("sortDirection", getLinkChainSortDirection(pageing.getOrder().get(0).get("dir")));
            } else {
                hashmapParam.put("sortColumn", getLinkChainSortColumn(pageing.getColumns().get(0).get("data")));
                hashmapParam.put("sortDirection", "ASC");
            } 
            hashmapParam.put("start", pageing.getStart());
            hashmapParam.put("end", pageing.getLength());

            list = commonService.getLinkChainList(hashmapParam);
			
            int records = commonService.getQueryTotalCnt();

            pageing.setRecords(records);
            pageing.setTotal((int) Math.ceil((double) records / (double) pageing.getLength()));

            hashmapResult.put("draw", pageing.getDraw());
            hashmapResult.put("recordsTotal", pageing.getRecords());
            hashmapResult.put("recordsFiltered", pageing.getRecords());
            hashmapResult.put("data", list);

            jString = gson.toJson(hashmapResult);
        } catch (Exception e) {
            e.printStackTrace();
        }

        return jString;  
    }  

	static String getLinkChainSortColumn(Object requestedColumn) {
		String column = String.valueOf(requestedColumn);
		switch (column) {
			case "chain_nm":
			case "biz_no":
			case "ceo_nm":
			case "chain_tel_no":
				return column;
			default:
				return "chain_nm";
		}
	}

	static String getLinkChainSortDirection(Object requestedDirection) {
		return "ASC".equalsIgnoreCase(String.valueOf(requestedDirection))
				? "ASC"
				: "DESC";
	}

	@RequestMapping(value="/getShiftChainList")
	public @ResponseBody ReturnDataVO getShiftChainList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		ReturnDataVO result = new ReturnDataVO();
		System.out.println("hashmapParam : " + hashmapParam);
		try {
			list = commonService.getShiftChainList(hashmapParam);
			
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="/getAgencyList")
	public @ResponseBody ReturnDataVO getAgencyList(@RequestParam HashMap<String, String> hashmapParam, HttpSession session){
		List<HashMap<String, Object>> list = new ArrayList<HashMap<String,Object>>();
		SessionVO member = (SessionVO) session.getAttribute("S_USER");
        hashmapParam.put("userCorpCd", member.getUserCorpCd());
		hashmapParam.put("userCorpType", member.getUserCorpType());
		// System.out.println(hashmapParam.get("userCorpCd"));        
		ReturnDataVO result = new ReturnDataVO();
		try {
			list = commonService.getAgencyList(hashmapParam);
			result.setResultCode("S000");
			result.setData(list);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}


	@RequestMapping(value="/getPreWorkDay")
	public @ResponseBody ReturnDataVO getPreWorkDay(@RequestParam HashMap<String, String> hashmapParam){
		String nDate ="";
		ReturnDataVO result = new ReturnDataVO();
		try {
			nDate = commonService.getPreWorkDay();
			result.setResultCode("S000");
			result.setData(nDate);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="/getPreNextDay")
	public @ResponseBody ReturnDataVO getPreNextDay(@RequestParam HashMap<String, String> hashmapParam){
		String nDate ="";
		ReturnDataVO result = new ReturnDataVO();
		try {
			nDate = commonService.getNextWorkDay();
			result.setResultCode("S000");
			result.setData(nDate);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="/getNearWorkDay")
	public @ResponseBody ReturnDataVO getNearWorkDay(@RequestParam HashMap<String, String> hashmapParam){
		String nDate ="";
		ReturnDataVO result = new ReturnDataVO();
		try {
			nDate = commonService.getNearWorkDay();
			result.setResultCode("S000");
			result.setData(nDate);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	

	@RequestMapping(value="/getToDay")
	public @ResponseBody ReturnDataVO getToDay(@RequestParam HashMap<String, String> hashmapParam){
		String nDate ="";
		ReturnDataVO result = new ReturnDataVO();
		try {
			nDate = commonService.getToDay();
			result.setResultCode("S000");
			result.setData(nDate);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}

	@RequestMapping(value="/getJobSeq")	
	public @ResponseBody ReturnDataVO getJobSeq(@RequestParam HashMap<String, String> hashmapParam){
		String jobSeq ="";

		ReturnDataVO result = new ReturnDataVO();
		try {
			jobSeq = commonService.getJobSeq(hashmapParam.get("main_code"), hashmapParam.get("sub_code"));
			result.setResultCode("S000");
			result.setData(jobSeq);
		} catch (Exception e) {
			result.setResultMsg(null);
			result.setResultCode("S999");
			e.printStackTrace();
		}
		return result;
	}
	 
}
