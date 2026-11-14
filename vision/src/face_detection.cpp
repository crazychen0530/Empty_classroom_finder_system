#include <opencv2/opencv.hpp>
#define NOMINMAX
#include <windows.h>
#include <winhttp.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <deque>
#include <iostream>
#include <mutex>
#include <regex>
#include <string>
#include <thread>

struct Handle {
    HINTERNET h;
    explicit Handle(HINTERNET value): h(value) {}
    ~Handle() { if (h) WinHttpCloseHandle(h); }
    operator HINTERNET() const { return h; }
};
std::atomic<bool> running(true);
std::string cameraToken;
long long configVersion=1;
BOOL WINAPI onSignal(DWORD) { running=false; return TRUE; }

bool report(const std::wstring& url, const std::string& room, int count, long long captured) {
    URL_COMPONENTS parts{}; parts.dwStructSize=sizeof(parts);
    parts.dwHostNameLength=parts.dwUrlPathLength=parts.dwExtraInfoLength=(DWORD)-1;
    if (!WinHttpCrackUrl(url.c_str(), 0, 0, &parts)) return false;
    std::wstring host(parts.lpszHostName,parts.dwHostNameLength);
    std::wstring path(parts.lpszUrlPath,parts.dwUrlPathLength);
    Handle session(WinHttpOpen(L"CampusVision/2",WINHTTP_ACCESS_TYPE_NO_PROXY,
                              WINHTTP_NO_PROXY_NAME,WINHTTP_NO_PROXY_BYPASS,0));
    if (!session.h) return false;
    WinHttpSetTimeouts(session,2000,2000,2000,2000);
    Handle connection(WinHttpConnect(session,host.c_str(),parts.nPort,0));
    if (!connection.h) return false;
    Handle request(WinHttpOpenRequest(connection,L"POST",path.c_str(),NULL,
        WINHTTP_NO_REFERER,WINHTTP_DEFAULT_ACCEPT_TYPES,
        parts.nScheme==INTERNET_SCHEME_HTTPS ? WINHTTP_FLAG_SECURE : 0));
    if (!request.h) return false;
    std::string data="{\"count\":"+std::to_string(count)+",\"capturedAt\":"+std::to_string(captured)+",\"configVersion\":"+std::to_string(configVersion)+"}";
    std::wstring headers=L"Content-Type: application/json\r\nX-Camera-Token: "+std::wstring(cameraToken.begin(),cameraToken.end())+L"\r\n";
    if (!WinHttpSendRequest(request,headers.c_str(),(DWORD)-1,
            &data[0],(DWORD)data.size(),(DWORD)data.size(),0) || !WinHttpReceiveResponse(request,NULL)) return false;
    DWORD status=0,size=sizeof(status);
    WinHttpQueryHeaders(request,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,NULL,&status,&size,NULL);
    std::string body; char buf[2048]; DWORD read=0;
    while (WinHttpReadData(request,buf,sizeof(buf),&read) && read) { body.append(buf,read); if(body.size()>8192) return false; }
    bool ok=status==200 && std::regex_search(body,std::regex("\"code\"\\s*:\\s*200"));
    if (!ok) std::cerr << "Report rejected: HTTP " << status << " " << body << std::endl;
    return ok;
}

int main(int argc,char** argv) {
    std::string model="vision/models/haarcascade_frontalface_default.xml",room,imagePath;
    std::wstring endpoint=L"";
    int camera=0,duration=0; bool headless=false;
    try {
        for (int i=1;i<argc;i++) {
            std::string arg=argv[i];
            if(arg=="--headless") { headless=true; continue; }
            if(arg=="--help") { std::cout<<"--room ROOM --camera INDEX --model PATH --backend URL --duration SECONDS --headless --image PATH (offline detection only)\n"; return 0; }
            if(i+1>=argc) throw std::runtime_error("Missing option value");
            std::string value=argv[++i];
            if(arg=="--room") room=value;
            else if(arg=="--camera") camera=std::stoi(value);
            else if(arg=="--model") model=value;
            else if(arg=="--duration") duration=std::stoi(value);
            else if(arg=="--image") imagePath=value;
            else if(arg=="--backend") endpoint=std::wstring(value.begin(),value.end());
            else throw std::runtime_error("Unknown option: "+arg);
        }
        if(!std::regex_match(room,std::regex("[A-Za-z0-9_-]{1,20}"))) throw std::runtime_error("Set --room to an existing room number");
        cv::CascadeClassifier detector;
        if(!detector.load(model)) throw std::runtime_error("Cannot load model: "+model);
        cv::setNumThreads(2);
        auto detect=[&](cv::Mat& frame) {
            cv::Mat scaledFrame,gray;
            double scale=std::min(1.0,640.0/frame.cols);
            cv::resize(frame,scaledFrame,cv::Size(),scale,scale);
            cv::cvtColor(scaledFrame,gray,cv::COLOR_BGR2GRAY);
            cv::equalizeHist(gray,gray);
            std::vector<cv::Rect> faces;
            detector.detectMultiScale(gray,faces,1.1,5,0,cv::Size(30,30));
            for(auto r:faces) cv::rectangle(frame,cv::Rect(cvRound(r.x/scale),cvRound(r.y/scale),cvRound(r.width/scale),cvRound(r.height/scale)),cv::Scalar(80,200,100),2);
            return (int)faces.size();
        };
        if(!imagePath.empty()) {
            auto frame=cv::imread(imagePath);
            if(frame.empty()) throw std::runtime_error("Cannot read test image");
            std::cout<<"Offline image faces="<<detect(frame)<<"; no live report sent"<<std::endl;
            return 0;
        }
        const char* token=std::getenv("CAMPUS_CAMERA_TOKEN");
        if(!token || endpoint.empty()) throw std::runtime_error("Set CAMPUS_CAMERA_TOKEN and --backend to the device observations URL");
        cameraToken=token;
        const char* version=std::getenv("CAMPUS_CAMERA_CONFIG_VERSION");
        if(version) configVersion=std::stoll(version);
        const char* sourceEnv=std::getenv("CAMPUS_CAMERA_SOURCE");
        std::string source=sourceEnv?sourceEnv:"";
        cv::VideoCapture cap;
        bool opened=false;
        if(!source.empty() && source.find("://")!=std::string::npos) opened=cap.open(source,cv::CAP_FFMPEG);
        else { if(!source.empty()) camera=std::stoi(source); opened=cap.open(camera,cv::CAP_DSHOW)||cap.open(camera,cv::CAP_MSMF); }
        if(!opened)
            throw std::runtime_error("Camera unavailable. Connect a camera, enable Windows camera access, and check --camera index.");
        cap.set(cv::CAP_PROP_FRAME_WIDTH,640); cap.set(cv::CAP_PROP_FRAME_HEIGHT,480);
        cap.set(cv::CAP_PROP_BUFFERSIZE,1);
        SetConsoleCtrlHandler(onSignal,TRUE);
        std::mutex mutex; std::condition_variable wake;
        int latest=0; long long latestCaptured=0; bool pending=false,finished=false;
        std::thread sender([&] {
            while(true) {
                std::unique_lock<std::mutex> lock(mutex);
                wake.wait(lock,[&]{return pending||finished;});
                if(finished&&!pending) break;
                int value=latest; long long captured=latestCaptured; pending=false; lock.unlock();
                bool ok=report(endpoint,room,value,captured);
                std::cout<<"room="<<room<<" count="<<value<<" upload="<<(ok?"OK":"FAILED (retry next heartbeat)")<<std::endl;
            }
        });
        int result=0;
        try {
            std::deque<int> history;
            auto start=std::chrono::steady_clock::now(),last=start-std::chrono::seconds(3);
            while(running) {
                cv::Mat frame;
                if(!cap.read(frame)||frame.empty()) throw std::runtime_error("Camera disconnected or empty frame");
                auto captured=std::chrono::duration_cast<std::chrono::seconds>(std::chrono::system_clock::now().time_since_epoch()).count();
                int count=detect(frame);
                history.push_back(count); if(history.size()>5) history.pop_front();
                std::vector<int> samples(history.begin(),history.end()); std::sort(samples.begin(),samples.end());
                int smoothed=samples[samples.size()/2];
                auto now=std::chrono::steady_clock::now();
                if(now-last>=std::chrono::seconds(3)) {
                    { std::lock_guard<std::mutex> lock(mutex); latest=smoothed; latestCaptured=captured; pending=true; }
                    wake.notify_one(); last=now;
                }
                if(!headless) {
                    cv::putText(frame,"Room "+room+" | Faces "+std::to_string(smoothed)+" | ESC to exit",cv::Point(12,25),cv::FONT_HERSHEY_SIMPLEX,0.6,cv::Scalar(80,200,100),2);
                    cv::imshow("Campus Vision",frame); if(cv::waitKey(1)==27) break;
                }
                if(duration>0 && now-start>=std::chrono::seconds(duration)) break;
                std::this_thread::sleep_for(std::chrono::milliseconds(50));
            }
        } catch(const std::exception& e) { std::cerr<<e.what()<<std::endl; result=2; }
        { std::lock_guard<std::mutex> lock(mutex); finished=true; }
        wake.notify_all(); sender.join(); cap.release(); cv::destroyAllWindows();
        return result;
    } catch(const std::exception& e) { std::cerr<<e.what()<<std::endl; return 2; }
}
