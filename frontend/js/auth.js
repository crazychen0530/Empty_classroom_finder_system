const auth = {
    isLoggedIn() {
        const token = localStorage.getItem('token');
        return !!token;
    },

    isAdmin() {
        const role = localStorage.getItem('role');
        return role === 'ADMIN';
    },

    getUsername() {
        return localStorage.getItem('username');
    },

    getUserId() {
        return localStorage.getItem('userId');
    },

    logout() {
        localStorage.removeItem('token');
        localStorage.removeItem('username');
        localStorage.removeItem('role');
        localStorage.removeItem('userId');
        window.location.href = 'login.html';
    },

    checkAuth() {
        const userInfo = document.getElementById('userInfo');
        const logoutBtn = document.getElementById('logoutBtn');
        const adminLink = document.getElementById('adminLink');

        if (this.isLoggedIn()) {
            const username = this.getUsername();
            const role = this.getRole();
            if (userInfo) {
                userInfo.textContent = `欢迎, ${username} (${role === 'ADMIN' ? '管理员' : '用户'})`;
            }
            if (logoutBtn) {
                logoutBtn.style.display = 'inline';
                logoutBtn.addEventListener('click', (e) => {
                    e.preventDefault();
                    this.logout();
                });
            }
            if (adminLink && role === 'ADMIN') {
                adminLink.style.display = 'inline';
                adminLink.href = 'admin.html';
            }
        } else {
            if (userInfo) {
                userInfo.innerHTML = '<a href="login.html">登录</a> | <a href="register.html">注册</a>';
            }
        }
    },

    getRole() {
        return localStorage.getItem('role');
    }
};
