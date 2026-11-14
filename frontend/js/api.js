const API_BASE_URL = location.protocol === 'file:' ? 'http://localhost:8080' : location.origin;
const api = {
    async request(method, url, data = null) {
        const controller = new AbortController();
        const timer = setTimeout(() => controller.abort(), 10000);
        const headers = { 'Content-Type': 'application/json' };
        const token = localStorage.getItem('token');
        if (token) headers.Authorization = 'Bearer ' + token;
        try {
            const response = await fetch(API_BASE_URL + url, {
                method, headers, signal: controller.signal,
                body: data != null && ['POST','PUT'].includes(method) ? JSON.stringify(data) : undefined
            });
            if (!response.ok) throw new Error('服务暂不可用（HTTP ' + response.status + '）');
            const result = await response.json();
            if (result.code !== 200) {
                if (result.code === 401) {
                    ['token','username','role','userId'].forEach(key => localStorage.removeItem(key));
                }
                throw new Error(result.message || '请求未完成');
            }
            return result;
        } catch (error) {
            if (error.name === 'AbortError') throw new Error('请求超时，请检查服务连接后重试');
            if (error instanceof TypeError) throw new Error('无法连接后端，请检查服务是否已启动');
            throw error;
        } finally { clearTimeout(timer); }
    },
    get(url) { return this.request('GET', url); },
    post(url, data) { return this.request('POST', url, data); },
    put(url, data) { return this.request('PUT', url, data); },
    delete(url) { return this.request('DELETE', url); }
};

function uiEscape(value) { return String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }
